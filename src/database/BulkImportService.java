package database;

import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Validates .xlsx import files and applies confirmed imports through SQLite transactions. */
public final class BulkImportService {
    private static final int MAX_FILE_BYTES = 25 * 1024 * 1024;
    private static final int MAX_DATA_ROWS = 50_000;
    private final AdminAuthenticator authenticator;
    private final AuthenticatedUser user;

    public BulkImportService(AdminAuthenticator authenticator, AuthenticatedUser user) {
        this.authenticator = authenticator;
        this.user = user;
        requireAdmin();
    }

    public enum ImportType {
        STUDENTS("Students", "Students_Template.xlsx", List.of("Name (Required)", "Email (Required)",
                "Phone (Required)", "Department (Required)", "Enrollment Year (Required)")),
        TEACHERS("Teachers", "Teachers_Template.xlsx", List.of("Name (Required)", "Email (Required)",
                "Phone (Required)", "Department (Required)", "Username (Required)", "Password (Required)")),
        COURSES("Courses", "Courses_Template.xlsx", List.of("Course Code (Required)", "Course Name (Required)",
                "Description (Optional)", "Credit Hours (Optional)")),
        STUDENT_ENROLLMENTS("Student Enrollments", "Student_Enrollments_Template.xlsx",
                List.of("Student Email (Required)", "Course Code (Required)")),
        TEACHER_ASSIGNMENTS("Teacher Assignments", "Teacher_Assignments_Template.xlsx",
                List.of("Teacher Email (Required)", "Course Code (Required)"));

        private final String label;
        private final String templateFile;
        private final List<String> headers;

        ImportType(String label, String templateFile, List<String> headers) {
            this.label = label;
            this.templateFile = templateFile;
            this.headers = headers;
        }

        public String label() { return label; }
        public String templateFile() { return templateFile; }
        public List<String> headers() { return headers; }
        @Override public String toString() { return label; }
    }

    /** A display-safe row: passwords are deliberately omitted from values and messages. */
    public record PreviewRow(int spreadsheetRow, List<String> values, List<String> errors,
            List<String> warnings) {
        public PreviewRow {
            values = List.copyOf(values);
            errors = List.copyOf(errors);
            warnings = List.copyOf(warnings);
        }
        public boolean valid() { return errors.isEmpty(); }
    }

    /** Holds the validated, display-safe preview and its private import payload until confirmed/cancelled. */
    public static final class ImportPreview implements AutoCloseable {
        private final ImportType type;
        private final List<PreviewRow> rows;
        private final List<Payload> payloads;
        private final List<String> globalErrors;
        private boolean consumed;

        private ImportPreview(ImportType type, List<PreviewRow> rows, List<Payload> payloads,
                List<String> globalErrors) {
            this.type = type;
            this.rows = List.copyOf(rows);
            this.payloads = new ArrayList<>(payloads);
            this.globalErrors = List.copyOf(globalErrors);
        }
        public ImportType type() { return type; }
        public List<PreviewRow> rows() { return rows; }
        public List<String> globalErrors() { return globalErrors; }
        public int errorCount() { return (int) rows.stream().filter(row -> !row.valid()).count() + globalErrors.size(); }
        public int warningCount() { return (int) rows.stream().mapToLong(row -> row.warnings().size()).sum(); }
        public int validCount() { return (int) rows.stream().filter(PreviewRow::valid).count(); }
        public boolean isImportable() { return !consumed && !rows.isEmpty() && errorCount() == 0; }
        @Override public void close() { clear(); }
        private void clear() {
            payloads.clear();
            consumed = true;
        }
    }

    public record ImportResult(int importedRows) { }

    /** Creates a real .xlsx template with styled headers, filters, widths, and a frozen header row. */
    public void writeTemplate(ImportType type, Path destination) throws IOException {
        if (type == null || destination == null) throw new IllegalArgumentException("A type and destination are required.");
        Path parent = destination.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        try (Workbook workbook = new XSSFWorkbook(); OutputStream output = Files.newOutputStream(destination)) {
            Sheet sheet = workbook.createSheet(type.label());
            Row header = sheet.createRow(0);
            header.setHeightInPoints(28);
            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.MEDIUM);
            headerStyle.setBottomBorderColor(IndexedColors.TURQUOISE.getIndex());
            Font font = workbook.createFont();
            font.setBold(true);
            font.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(font);
            headerStyle.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.LEFT);
            for (int index = 0; index < type.headers().size(); index++) {
                Cell cell = header.createCell(index);
                cell.setCellValue(type.headers().get(index));
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(index, Math.min(45 * 256,
                        Math.max(18 * 256, (type.headers().get(index).length() + 5) * 256)));
            }
            sheet.createFreezePane(0, 1);
            sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, type.headers().size() - 1));
            workbook.write(output);
        }
    }

    /** Parses and validates a workbook without writing any database rows. */
    public ImportPreview preview(ImportType type, Path workbookPath) throws IOException, SQLException {
        requireAdmin();
        if (type == null || workbookPath == null) throw new IllegalArgumentException("An import type and workbook are required.");
        if (!Files.isRegularFile(workbookPath)) throw new IOException("Select an existing Excel workbook.");
        if (Files.size(workbookPath) > MAX_FILE_BYTES) throw new IOException("Excel files must be 25 MB or smaller.");
        List<PreviewRow> displayRows = new ArrayList<>();
        List<Payload> payloads = new ArrayList<>();
        List<String> globalErrors = new ArrayList<>();
        try (InputStream input = Files.newInputStream(workbookPath); Workbook workbook = new XSSFWorkbook(input)) {
            if (workbook.getNumberOfSheets() == 0) throw new IOException("The workbook does not contain a worksheet.");
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet.getPhysicalNumberOfRows() == 0) throw new IOException("The worksheet is empty.");
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            Map<String, Integer> columns = resolveHeaders(type, headerRow, formatter, evaluator);
            ImportSnapshot snapshot = readSnapshot(type);
            Set<String> seen = new HashSet<>();
            int rowLimit = Math.min(sheet.getLastRowNum(), sheet.getFirstRowNum() + MAX_DATA_ROWS);
            if (sheet.getLastRowNum() > rowLimit) {
                globalErrors.add("The workbook exceeds the maximum of " + MAX_DATA_ROWS + " data rows.");
            }
            for (int rowIndex = headerRow.getRowNum() + 1; rowIndex <= rowLimit; rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                List<String> cells = readCells(type, row, columns, formatter, evaluator);
                if (cells.stream().allMatch(String::isBlank) && !hasUnmappedData(row, columns, formatter, evaluator)) continue;
                List<String> errors = new ArrayList<>();
                List<String> warnings = new ArrayList<>();
                addUnexpectedCellErrors(row, columns, formatter, evaluator, errors);
                Payload payload = validateAndStage(type, cells, rowIndex + 1, snapshot, seen, errors, warnings);
                List<String> safeValues = type == ImportType.TEACHERS
                        ? List.copyOf(cells.subList(0, 5)) : List.copyOf(cells);
                displayRows.add(new PreviewRow(rowIndex + 1, safeValues, errors, warnings));
                payloads.add(payload);
                if (row != null && type == ImportType.TEACHERS) {
                    cells.set(5, "");
                    Integer passwordColumn = columns.get(normalizeHeader(type.headers().get(5)));
                    if (passwordColumn != null) {
                        Cell passwordCell = row.getCell(passwordColumn);
                        if (passwordCell != null) passwordCell.setBlank();
                    }
                }
            }
            if (displayRows.isEmpty()) globalErrors.add("The worksheet does not contain any data rows.");
        } catch (org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException exception) {
            clearPayloads(payloads);
            throw new IOException("Select a valid .xlsx Excel workbook.", exception);
        } catch (IOException exception) {
            clearPayloads(payloads);
            throw exception;
        } catch (RuntimeException exception) {
            clearPayloads(payloads);
            throw new IOException("The workbook could not be read. Check that it is a valid .xlsx file.", exception);
        }
        return new ImportPreview(type, displayRows, payloads, globalErrors);
    }

    /** Inserts every validated row atomically; a failed row rolls back the full import. */
    public ImportResult importConfirmed(ImportPreview preview) throws SQLException {
        requireAdmin();
        if (preview == null || !preview.isImportable()) {
            throw new IllegalStateException("Fix all validation errors and validate the workbook again before importing.");
        }
        try (Connection connection = DBConnection.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                int imported = writeRows(connection, preview.type, preview.payloads);
                connection.commit();
                preview.clear();
                return new ImportResult(imported);
            } catch (SQLException | RuntimeException exception) {
                try { connection.rollback(); } catch (SQLException rollback) { exception.addSuppressed(rollback); }
                if (exception instanceof SQLException sqlException) throw friendlyDatabaseError(sqlException, preview.type);
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    private static ImportSnapshot readSnapshot(ImportType type) throws SQLException {
        ImportSnapshot snapshot = new ImportSnapshot();
        try (Connection connection = DBConnection.getConnection()) {
            if (type == ImportType.STUDENTS) {
                loadIdMap(connection, "SELECT email,student_id FROM students", snapshot.studentsByEmail);
            } else if (type == ImportType.TEACHERS) {
                loadIdMap(connection, "SELECT email,teacher_id FROM teachers", snapshot.teachersByEmail);
                loadValues(connection, "SELECT username FROM teachers", snapshot.usernames);
            } else if (type == ImportType.COURSES) {
                loadIdMap(connection, "SELECT course_code,course_id FROM courses", snapshot.coursesByCode);
            } else {
                loadIdMap(connection, "SELECT email,student_id FROM students", snapshot.studentsByEmail);
                loadIdMap(connection, "SELECT email,teacher_id FROM teachers", snapshot.teachersByEmail);
                loadIdMap(connection, "SELECT course_code,course_id FROM courses", snapshot.coursesByCode);
                if (type == ImportType.STUDENT_ENROLLMENTS) {
                    try (Statement statement = connection.createStatement();
                            ResultSet result = statement.executeQuery("SELECT student_id,course_id FROM student_courses")) {
                        while (result.next()) snapshot.relationships.add(pair(result.getLong(1), result.getLong(2)));
                    }
                } else {
                    try (Statement statement = connection.createStatement();
                            ResultSet result = statement.executeQuery("SELECT teacher_id,course_id FROM course_teachers")) {
                        while (result.next()) snapshot.relationships.add(pair(result.getLong(1), result.getLong(2)));
                    }
                }
            }
        }
        return snapshot;
    }

    private static Payload validateAndStage(ImportType type, List<String> values, int spreadsheetRow,
            ImportSnapshot snapshot, Set<String> seen, List<String> errors, List<String> warnings) {
        switch (type) {
            case STUDENTS -> {
                require(values, 0, "Name", errors); requireEmail(values, 1, "Email", errors);
                require(values, 2, "Phone", errors); require(values, 3, "Department", errors);
                Integer year = integer(values, 4, "Enrollment Year", true, errors);
                String email = lower(value(values, 1));
                checkUnique(seen, "student:" + email, "Duplicate student email in this file.", errors);
                if (snapshot.studentsByEmail.containsKey(email)) errors.add("A student with this email already exists.");
                return errors.isEmpty() ? Payload.values(values) : null;
            }
            case TEACHERS -> {
                require(values, 0, "Name", errors); requireEmail(values, 1, "Email", errors);
                require(values, 2, "Phone", errors); require(values, 3, "Department", errors);
                require(values, 4, "Username", errors); require(values, 5, "Password", errors);
                String email = lower(value(values, 1)); String username = lower(value(values, 4));
                checkUnique(seen, "teacher-email:" + email, "Duplicate teacher email in this file.", errors);
                checkUnique(seen, "teacher-username:" + username, "Duplicate teacher username in this file.", errors);
                if (snapshot.teachersByEmail.containsKey(email)) errors.add("A teacher with this email already exists.");
                if (snapshot.usernames.contains(username)) errors.add("A teacher with this username already exists.");
                String passwordHash = null;
                if (errors.isEmpty()) {
                    try { passwordHash = PasswordHasher.hash(value(values, 5)); }
                    catch (GeneralSecurityException | IllegalArgumentException exception) {
                        errors.add("The teacher password could not be securely processed.");
                    }
                }
                return errors.isEmpty() ? Payload.teacher(values, passwordHash) : null;
            }
            case COURSES -> {
                require(values, 0, "Course Code", errors); require(values, 1, "Course Name", errors);
                String code = lower(value(values, 0));
                checkUnique(seen, "course:" + code, "Duplicate course code in this file.", errors);
                if (snapshot.coursesByCode.containsKey(code)) errors.add("A course with this code already exists.");
                if (value(values, 2).isBlank()) warnings.add("Description is empty.");
                Integer hours = integer(values, 3, "Credit Hours", false, errors);
                if (hours != null && hours <= 0) errors.add("Credit Hours must be a positive whole number.");
                return errors.isEmpty() ? Payload.values(values) : null;
            }
            case STUDENT_ENROLLMENTS, TEACHER_ASSIGNMENTS -> {
                boolean enrollment = type == ImportType.STUDENT_ENROLLMENTS;
                requireEmail(values, 0, enrollment ? "Student Email" : "Teacher Email", errors);
                require(values, 1, "Course Code", errors);
                String accountEmail = lower(value(values, 0)); String courseCode = lower(value(values, 1));
                Map<String, Long> people = enrollment ? snapshot.studentsByEmail : snapshot.teachersByEmail;
                Long personId = people.get(accountEmail); Long courseId = snapshot.coursesByCode.get(courseCode);
                if (!value(values, 0).isBlank() && personId == null) errors.add(enrollment
                        ? "No student exists with this email." : "No teacher exists with this email.");
                if (!value(values, 1).isBlank() && courseId == null) errors.add("No course exists with this code.");
                if (personId != null && courseId != null) {
                    String key = pair(personId, courseId);
                    if (!seen.add(key)) errors.add("Duplicate relationship in this file.");
                    if (snapshot.relationships.contains(key)) errors.add(enrollment
                            ? "This student is already enrolled in the course." : "This teacher is already assigned to the course.");
                }
                return errors.isEmpty() ? Payload.relationship(personId, courseId) : null;
            }
        }
        throw new IllegalStateException("Unsupported import type.");
    }

    private static int writeRows(Connection connection, ImportType type, List<Payload> payloads) throws SQLException {
        String sql = switch (type) {
            case STUDENTS -> "INSERT INTO students(name,email,phone,department,enrollment_year) VALUES(?,?,?,?,?)";
            case TEACHERS -> "INSERT INTO teachers(name,email,phone,department,username,password_hash) VALUES(?,?,?,?,?,?)";
            case COURSES -> "INSERT INTO courses(course_code,course_name,description,credit_hours) VALUES(?,?,?,?)";
            case STUDENT_ENROLLMENTS -> "INSERT INTO student_courses(student_id,course_id) VALUES(?,?)";
            case TEACHER_ASSIGNMENTS -> "INSERT INTO course_teachers(teacher_id,course_id) VALUES(?,?)";
        };
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (Payload payload : payloads) {
                List<String> values = payload.values;
                switch (type) {
                    case STUDENTS -> {
                        for (int i = 0; i < 4; i++) statement.setString(i + 1, values.get(i));
                        statement.setInt(5, Integer.parseInt(values.get(4)));
                    }
                    case TEACHERS -> {
                        for (int i = 0; i < 4; i++) statement.setString(i + 1, values.get(i));
                        statement.setString(5, values.get(4)); statement.setString(6, payload.passwordHash);
                    }
                    case COURSES -> {
                        statement.setString(1, values.get(0)); statement.setString(2, values.get(1));
                        if (values.get(2).isBlank()) statement.setNull(3, java.sql.Types.VARCHAR);
                        else statement.setString(3, values.get(2));
                        if (values.get(3).isBlank()) statement.setNull(4, java.sql.Types.INTEGER);
                        else statement.setInt(4, Integer.parseInt(values.get(3)));
                    }
                    case STUDENT_ENROLLMENTS, TEACHER_ASSIGNMENTS -> {
                        statement.setLong(1, payload.firstId); statement.setLong(2, payload.secondId);
                    }
                }
                statement.addBatch();
            }
            int[] result = statement.executeBatch();
            for (int count : result) if (count == Statement.EXECUTE_FAILED) throw new SQLException("A row could not be imported.");
            return result.length;
        }
    }

    private static Map<String, Integer> resolveHeaders(ImportType type, Row header,
            DataFormatter formatter, FormulaEvaluator evaluator) throws IOException {
        Map<String, Integer> found = new HashMap<>();
        for (Cell cell : header) {
            String name = normalizeHeader(formatter.formatCellValue(cell, evaluator));
            if (!name.isBlank() && found.put(name, cell.getColumnIndex()) != null)
                throw new IOException("The worksheet contains duplicate column headers.");
        }
        Map<String, Integer> selected = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        Set<String> expectedHeaders = new HashSet<>();
        for (String expected : type.headers()) {
            String key = normalizeHeader(expected);
            expectedHeaders.add(key);
            Integer index = found.get(key);
            if (index == null) missing.add(expected);
            else selected.put(key, index);
        }
        if (!missing.isEmpty()) throw new IOException("Required template columns are missing: " + String.join(", ", missing));
        List<String> unexpected = found.keySet().stream().filter(key -> !expectedHeaders.contains(key)).toList();
        if (!unexpected.isEmpty()) throw new IOException("Unexpected columns were found: " + String.join(", ", unexpected));
        return selected;
    }

    private static void addUnexpectedCellErrors(Row row, Map<String, Integer> columns,
            DataFormatter formatter, FormulaEvaluator evaluator, List<String> errors) {
        if (row == null) return;
        Set<Integer> expectedIndexes = new HashSet<>(columns.values());
        for (Cell cell : row) {
            if (!expectedIndexes.contains(cell.getColumnIndex())
                    && !formatter.formatCellValue(cell, evaluator).isBlank()) {
                errors.add("Unexpected data was found in an unmapped column.");
                return;
            }
        }
    }

    private static boolean hasUnmappedData(Row row, Map<String, Integer> columns,
            DataFormatter formatter, FormulaEvaluator evaluator) {
        if (row == null) return false;
        Set<Integer> expectedIndexes = new HashSet<>(columns.values());
        for (Cell cell : row) {
            if (!expectedIndexes.contains(cell.getColumnIndex())
                    && !formatter.formatCellValue(cell, evaluator).isBlank()) return true;
        }
        return false;
    }

    private static List<String> readCells(ImportType type, Row row, Map<String, Integer> columns,
            DataFormatter formatter, FormulaEvaluator evaluator) {
        List<String> values = new ArrayList<>();
        if (row == null) return type.headers().stream().map(ignored -> "").toList();
        for (String header : type.headers()) {
            Cell cell = row.getCell(columns.get(normalizeHeader(header)));
            String value = cell == null ? "" : formatter.formatCellValue(cell, evaluator);
            values.add(type == ImportType.TEACHERS && header.startsWith("Password") ? value : value.trim());
        }
        return values;
    }

    private static void require(List<String> values, int index, String label, List<String> errors) {
        if (value(values, index).isBlank()) errors.add(label + " is required.");
    }
    private static void requireEmail(List<String> values, int index, String label, List<String> errors) {
        String email = value(values, index);
        if (email.isBlank()) errors.add(label + " is required.");
        else if (!email.matches("(?i)^[A-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?(?:\\.[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?)+$"))
            errors.add(label + " must be a valid email address.");
    }
    private static Integer integer(List<String> values, int index, String label, boolean required, List<String> errors) {
        String input = value(values, index);
        if (input.isBlank()) {
            if (required) errors.add(label + " is required.");
            return null;
        }
        try {
            int number = new BigDecimal(input.replace(",", "")).intValueExact();
            if (label.equals("Enrollment Year") && (number < 1900 || number > 2200)) {
                errors.add("Enrollment Year must be between 1900 and 2200."); return null;
            }
            return number;
        } catch (NumberFormatException | ArithmeticException exception) {
            errors.add(label + " must be a whole number."); return null;
        }
    }
    private static void checkUnique(Set<String> seen, String key, String message, List<String> errors) {
        if (!seen.add(key)) errors.add(message);
    }
    private static String normalizeHeader(String value) {
        return value == null ? "" : value.replace("(Required)", "").replace("(Optional)", "")
                .trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
    private static String lower(String value) { return value == null ? "" : value.trim().toLowerCase(Locale.ROOT); }
    private static String value(List<String> values, int index) { return index < values.size() ? values.get(index).trim() : ""; }
    private static String pair(long first, long second) { return first + ":" + second; }

    private static void loadIdMap(Connection connection, String sql, Map<String, Long> target) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) target.put(lower(result.getString(1)), result.getLong(2));
        }
    }
    private static void loadValues(Connection connection, String sql, Set<String> target) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) target.add(lower(result.getString(1)));
        }
    }
    private static void clearPayloads(List<Payload> payloads) { payloads.clear(); }
    private void requireAdmin() {
        if (authenticator == null || user == null || user.role() != Role.ADMIN || !authenticator.isAuthenticated(user))
            throw new SecurityException("Bulk data import requires an active Admin session.");
    }
    private static SQLException friendlyDatabaseError(SQLException exception, ImportType type) {
        String message = exception.getMessage() == null ? "" : exception.getMessage().toLowerCase(Locale.ROOT);
        if (message.contains("unique constraint")) return new SQLException(
                "The database changed after validation and now contains a duplicate " + type.label().toLowerCase(Locale.ROOT) + " value. Validate the file again.", exception);
        if (message.contains("foreign key constraint")) return new SQLException(
                "A referenced student, teacher, or course changed after validation. Validate the file again.", exception);
        return new SQLException("The import could not be completed. No rows were saved.", exception);
    }

    private static final class ImportSnapshot {
        private final Map<String, Long> studentsByEmail = new HashMap<>();
        private final Map<String, Long> teachersByEmail = new HashMap<>();
        private final Map<String, Long> coursesByCode = new HashMap<>();
        private final Set<String> usernames = new HashSet<>();
        private final Set<String> relationships = new HashSet<>();
    }
    private static final class Payload {
        private final List<String> values;
        private final String passwordHash;
        private final long firstId;
        private final long secondId;
        private Payload(List<String> values, String passwordHash, long firstId, long secondId) {
            this.values = values; this.passwordHash = passwordHash; this.firstId = firstId; this.secondId = secondId;
        }
        private static Payload values(List<String> values) { return new Payload(List.copyOf(values), null, 0, 0); }
        private static Payload teacher(List<String> values, String hash) {
            return new Payload(List.copyOf(values.subList(0, 5)), hash, 0, 0);
        }
        private static Payload relationship(long first, long second) { return new Payload(List.of(), null, first, second); }
    }
}
