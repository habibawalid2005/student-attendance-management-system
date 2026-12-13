package database;

import database.BulkImportService.ImportPreview;
import database.BulkImportService.ImportType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import models.Course;
import models.Student;
import models.Teacher;

/** Standalone integration checks for xlsx templates, validation, hashing, and all import types. */
public final class BulkImportServiceTest {
    private BulkImportServiceTest() { }

    public static void main(String[] args) throws Exception {
        String token = UUID.randomUUID().toString().replace("-", "");
        String studentEmail = "bulk.student." + token + "@example.test";
        String teacherEmail = "bulk.teacher." + token + "@example.test";
        String username = "bulk_teacher_" + token;
        String password = "bulk secret " + token;
        String courseCode = "BULK-" + token;
        Path tempDirectory = Files.createTempDirectory("sams-bulk-import-");
        StudentDAO studentDAO = new StudentDAO();
        TeacherDAO teacherDAO = new TeacherDAO();
        CourseDAO courseDAO = new CourseDAO();
        StudentCourseDAO enrollmentDAO = new StudentCourseDAO();
        Student student = null;
        Teacher teacher = null;
        Course course = null;
        String adminUsername = "bulk_admin_" + token;
        String adminPassword = "bulk-admin-pass-" + token;
        AdminAuthenticator authenticator = new AdminAuthenticator(java.util.Map.of(
                AdminAuthenticator.ADMIN_USERNAME_ENV, adminUsername,
                AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV, PasswordHasher.hash(adminPassword)), teacherDAO);
        var admin = authenticator.authenticate(adminUsername, adminPassword);
        BulkImportService service = new BulkImportService(authenticator, admin);
        try {
            Path studentFile = filled(service, ImportType.STUDENTS, tempDirectory,
                    "Student " + token, studentEmail, "+20 100 000 0000", "Software", "2026");
            ImportPreview studentPreview = service.preview(ImportType.STUDENTS, studentFile);
            require(studentPreview.isImportable() && studentPreview.validCount() == 1,
                    "a valid student workbook should pass preview validation");
            require(studentDAO.searchStudents(token).isEmpty(), "preview validation must not write database rows");
            require(service.importConfirmed(studentPreview).importedRows() == 1,
                    "student import should insert exactly one row");
            student = studentDAO.searchStudents(token).stream().filter(row -> row.getEmail().equals(studentEmail)).findFirst().orElseThrow();

            ImportPreview duplicateStudent = service.preview(ImportType.STUDENTS, studentFile);
            require(!duplicateStudent.isImportable() && duplicateStudent.errorCount() > 0,
                    "existing duplicate student email should be reported before import");
            duplicateStudent.close();

            Path teacherFile = filled(service, ImportType.TEACHERS, tempDirectory,
                    "Teacher " + token, teacherEmail, "+20 111 000 0000", "Software", username, password);
            ImportPreview teacherPreview = service.preview(ImportType.TEACHERS, teacherFile);
            require(teacherPreview.isImportable() && teacherPreview.rows().get(0).values().size() == 5,
                    "teacher preview should omit the password column");
            require(teacherPreview.rows().stream().noneMatch(row -> row.values().contains(password)
                    || row.errors().stream().anyMatch(message -> message.contains(password))),
                    "teacher plaintext passwords must not appear in previews or messages");
            require(service.importConfirmed(teacherPreview).importedRows() == 1,
                    "teacher import should insert exactly one row");
            teacher = teacherDAO.searchTeachers(token).stream().filter(row -> row.getEmail().equals(teacherEmail)).findFirst().orElseThrow();
            require(teacher.getPassword().startsWith("$pbkdf2-sha256$") && !teacher.getPassword().equals(password),
                    "teacher password should be stored using the existing password hash format");
            require(teacherDAO.authenticateTeacher(username, password) != null,
                    "imported teacher password should authenticate through the existing verifier");

            Path courseFile = filled(service, ImportType.COURSES, tempDirectory,
                    courseCode, "Bulk Course " + token, "", "3");
            ImportPreview coursePreview = service.preview(ImportType.COURSES, courseFile);
            require(coursePreview.isImportable() && coursePreview.warningCount() > 0,
                    "optional blank course description should be a reviewable warning");
            require(service.importConfirmed(coursePreview).importedRows() == 1,
                    "course import should insert exactly one row");
            course = courseDAO.searchCourses(token).stream().filter(row -> row.getCourseCode().equals(courseCode)).findFirst().orElseThrow();

            Path enrollmentFile = filled(service, ImportType.STUDENT_ENROLLMENTS, tempDirectory,
                    studentEmail, courseCode);
            ImportPreview enrollmentPreview = service.preview(ImportType.STUDENT_ENROLLMENTS, enrollmentFile);
            require(enrollmentPreview.isImportable(), "existing student and course should validate for enrollment");
            require(service.importConfirmed(enrollmentPreview).importedRows() == 1,
                    "student enrollment import should insert exactly one row");
            require(enrollmentDAO.isStudentEnrolled(student.getStudentId(), course.getCourseId()),
                    "imported student enrollment should be persisted");
            ImportPreview duplicateEnrollment = service.preview(ImportType.STUDENT_ENROLLMENTS, enrollmentFile);
            require(!duplicateEnrollment.isImportable(), "existing enrollments should be rejected during preview");
            duplicateEnrollment.close();

            Path assignmentFile = filled(service, ImportType.TEACHER_ASSIGNMENTS, tempDirectory,
                    teacherEmail, courseCode);
            ImportPreview assignmentPreview = service.preview(ImportType.TEACHER_ASSIGNMENTS, assignmentFile);
            require(assignmentPreview.isImportable(), "existing teacher and course should validate for assignment");
            require(service.importConfirmed(assignmentPreview).importedRows() == 1,
                    "teacher assignment import should insert exactly one row");
            long importedTeacherId = teacher.getTeacherId();
            require(courseDAO.getTeachersForCourse(course.getCourseId()).stream()
                    .anyMatch(row -> row.getTeacherId() == importedTeacherId),
                    "imported teacher assignment should be persisted");
            ImportPreview duplicateAssignment = service.preview(ImportType.TEACHER_ASSIGNMENTS, assignmentFile);
            require(!duplicateAssignment.isImportable(), "existing teacher assignments should be rejected during preview");
            duplicateAssignment.close();

            System.out.println("BulkImportService integration checks passed.");
        } finally {
            authenticator.clearSession(admin);
            if (student != null && course != null && enrollmentDAO.isStudentEnrolled(student.getStudentId(), course.getCourseId()))
                enrollmentDAO.removeStudentFromCourse(student.getStudentId(), course.getCourseId());
            if (teacher != null && course != null) {
                try { courseDAO.removeTeacherFromCourse(course.getCourseId(), teacher.getTeacherId()); }
                catch (java.sql.SQLException ignored) { }
            }
            if (course != null) courseDAO.deleteCourse(course.getCourseId());
            if (student != null) studentDAO.deleteStudent(student.getStudentId());
            if (teacher != null) teacherDAO.deleteTeacher(teacher.getTeacherId());
            try (var files = Files.list(tempDirectory)) {
                for (Path file : files.toList()) Files.deleteIfExists(file);
            }
            Files.deleteIfExists(tempDirectory);
        }
    }

    private static Path filled(BulkImportService service, ImportType type, Path directory, String... values)
            throws Exception {
        Path file = directory.resolve(type.templateFile());
        service.writeTemplate(type, file);
        Path rewritten = directory.resolve(type.name() + "_filled.xlsx");
        try (Workbook workbook = WorkbookFactory.create(file.toFile())) {
            Row row = workbook.getSheetAt(0).createRow(1);
            for (int index = 0; index < values.length; index++) row.createCell(index).setCellValue(values[index]);
            try (var output = Files.newOutputStream(rewritten)) { workbook.write(output); }
        }
        Files.move(rewritten, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return file;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
