package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.HashSet;
import models.Attendance;

/** JDBC data access for attendance records. */
public class AttendanceDAO {
    private static final String ATTENDANCE_COLUMNS = "attendance_id, student_id, session_id, status, recorded_at";

    /** Marks a student present or absent and uses the database timestamp default when omitted. */
    public void markAttendance(Attendance attendance) throws SQLException {
        Objects.requireNonNull(attendance, "attendance must not be null");
        validateAttendance(attendance, false);
        String normalizedStatus = normalizeStatus(attendance.getStatus());
        String recordedAt = nonblankOrNull(attendance.getRecordedAt());
        String sql = recordedAt == null
                ? "INSERT INTO attendance (student_id, session_id, status) VALUES (?, ?, ?)"
                : "INSERT INTO attendance (student_id, session_id, status, recorded_at) VALUES (?, ?, ?, ?)";

        try (Connection connection = DBConnection.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                requireOpenSession(connection, attendance.getSessionId());
                requireStudentEnrolledInSessionCourse(connection, attendance.getStudentId(), attendance.getSessionId());
                long attendanceId;
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setLong(1, attendance.getStudentId());
                    statement.setLong(2, attendance.getSessionId());
                    statement.setString(3, normalizedStatus);
                    if (recordedAt != null) {
                        statement.setString(4, recordedAt);
                    }
                    statement.executeUpdate();
                    try (ResultSet generatedKeys = statement.getGeneratedKeys()) {
                        attendanceId = generatedKeys.next()
                                ? generatedKeys.getLong(1)
                                : readLastInsertId(connection);
                    }
                }
                String storedRecordedAt = recordedAt == null
                        ? findRecordedAt(connection, attendanceId)
                        : recordedAt;
                connection.commit();
                attendance.setAttendanceId(attendanceId);
                attendance.setStatus(normalizedStatus);
                attendance.setRecordedAt(storedRecordedAt);
            } catch (SQLException exception) {
                rollback(connection, exception);
                throw translateAttendanceException(exception);
            } catch (RuntimeException exception) {
                rollback(connection, exception);
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    /** Updates a record while preserving recorded_at and rejecting closed sessions. */
    public void updateAttendance(Attendance attendance) throws SQLException {
        Objects.requireNonNull(attendance, "attendance must not be null");
        requirePositiveId(attendance.getAttendanceId(), "attendanceId");
        validateAttendance(attendance, true);
        String normalizedStatus = normalizeStatus(attendance.getStatus());
        String sql = "UPDATE attendance SET student_id = ?, session_id = ?, status = ? "
                + "WHERE attendance_id = ?";

        try (Connection connection = DBConnection.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                String existingRecordedAt = findRecordedAt(connection, attendance.getAttendanceId());
                if (existingRecordedAt == null) {
                    throw new SQLException("No attendance record found with ID " + attendance.getAttendanceId() + '.');
                }
                requireStudentEnrolledInSessionCourse(connection, attendance.getStudentId(), attendance.getSessionId());
                requireOpenSession(connection, attendance.getSessionId());

                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setLong(1, attendance.getStudentId());
                    statement.setLong(2, attendance.getSessionId());
                    statement.setString(3, normalizedStatus);
                    statement.setLong(4, attendance.getAttendanceId());
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("Attendance update did not affect exactly one row.");
                    }
                }
                connection.commit();
                attendance.setStatus(normalizedStatus);
                attendance.setRecordedAt(existingRecordedAt);
            } catch (SQLException exception) {
                rollback(connection, exception);
                throw translateAttendanceException(exception);
            } catch (RuntimeException exception) {
                rollback(connection, exception);
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    /**
     * Saves the complete roster for one open session atomically. Existing
     * records are updated when their status changed; new records are inserted.
     */
    public ManualBatchResult saveManualAttendanceBatch(long sessionId, Map<Long, String> statuses)
            throws SQLException {
        return saveManualAttendanceBatch(sessionId, statuses, null);
    }

    /** Saves the roster only when the teacher owns the session. */
    public ManualBatchResult saveManualAttendanceBatchForTeacher(long sessionId, Map<Long, String> statuses,
            long teacherId) throws SQLException {
        requirePositiveId(teacherId, "teacherId");
        return saveManualAttendanceBatch(sessionId, statuses, teacherId);
    }

    private ManualBatchResult saveManualAttendanceBatch(long sessionId, Map<Long, String> statuses,
            Long teacherId) throws SQLException {
        requirePositiveId(sessionId, "sessionId");
        Objects.requireNonNull(statuses, "statuses must not be null");
        if (statuses.isEmpty()) throw new IllegalArgumentException("Attendance batch must include the full roster.");

        Map<Long, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<Long, String> entry : statuses.entrySet()) {
            Long studentId = entry.getKey();
            if (studentId == null || studentId <= 0) throw new IllegalArgumentException("studentId must be positive.");
            normalized.put(studentId, normalizeStatus(entry.getValue()));
        }

        try (Connection connection = DBConnection.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                long courseId;
                String sessionStatus;
                long sessionTeacherId;
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT course_id, teacher_id, status FROM sessions WHERE session_id = ?")) {
                    statement.setLong(1, sessionId);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        if (!resultSet.next()) throw new SQLException("The specified session does not exist.");
                        courseId = resultSet.getLong("course_id");
                        sessionTeacherId = resultSet.getLong("teacher_id");
                        sessionStatus = resultSet.getString("status");
                    }
                }
                if (teacherId != null && sessionTeacherId != teacherId)
                    throw new SecurityException("This session is not assigned to your Teacher account.");
                if (!"OPEN".equalsIgnoreCase(sessionStatus)) {
                    throw new IllegalStateException("This session is CLOSED. New attendance cannot be recorded.");
                }

                Set<Long> enrolledIds = new HashSet<>();
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT student_id FROM student_courses WHERE course_id = ?")) {
                    statement.setLong(1, courseId);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        while (resultSet.next()) enrolledIds.add(resultSet.getLong("student_id"));
                    }
                }
                if (enrolledIds.isEmpty() || !enrolledIds.equals(normalized.keySet())) {
                    throw new IllegalArgumentException("Attendance must include exactly every student enrolled in this course.");
                }

                int inserted = 0;
                int updated = 0;
                int unchanged = 0;
                int completedRecords = 0;
                for (Map.Entry<Long, String> entry : normalized.entrySet()) {
                    long studentId = entry.getKey();
                    String status = entry.getValue();
                    Long attendanceId = null;
                    String existingStatus = null;
                    try (PreparedStatement statement = connection.prepareStatement(
                            "SELECT attendance_id, status FROM attendance WHERE student_id = ? AND session_id = ?")) {
                        statement.setLong(1, studentId);
                        statement.setLong(2, sessionId);
                        try (ResultSet resultSet = statement.executeQuery()) {
                            if (resultSet.next()) {
                                attendanceId = resultSet.getLong("attendance_id");
                                existingStatus = resultSet.getString("status");
                            }
                        }
                    }

                    if (attendanceId == null) {
                        try (PreparedStatement statement = connection.prepareStatement(
                                "INSERT INTO attendance (student_id, session_id, status) VALUES (?, ?, ?)")) {
                            statement.setLong(1, studentId);
                            statement.setLong(2, sessionId);
                            statement.setString(3, status);
                            statement.executeUpdate();
                        }
                        inserted++;
                    } else if (!status.equalsIgnoreCase(existingStatus)) {
                        try (PreparedStatement statement = connection.prepareStatement(
                                "UPDATE attendance SET status = ? WHERE attendance_id = ?")) {
                            statement.setString(1, status);
                            statement.setLong(2, attendanceId);
                            if (statement.executeUpdate() != 1) {
                                throw new SQLException("Attendance record changed while saving the roster.");
                            }
                        }
                        updated++;
                    } else {
                        unchanged++;
                    }
                    afterManualBatchMutation(++completedRecords);
                }
                connection.commit();
                return new ManualBatchResult(inserted, updated, unchanged);
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    exception.addSuppressed(rollbackException);
                }
                if (exception instanceof SQLException sqlException) throw translateAttendanceException(sqlException);
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    /** Test seam used to force an error after a transaction has written a row. */
    void afterManualBatchMutation(int completedRecords) throws SQLException { }

    public record ManualBatchResult(int inserted, int updated, int unchanged) { }

    /** Deletes an attendance record by ID. */
    public void deleteAttendance(long attendanceId) throws SQLException {
        requirePositiveId(attendanceId, "attendanceId");
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM attendance WHERE attendance_id = ?")) {
            statement.setLong(1, attendanceId);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("No attendance record found with ID " + attendanceId + '.');
            }
        }
    }

    /** Returns an attendance record by ID, or {@code null} when absent. */
    public Attendance getAttendanceById(long attendanceId) throws SQLException {
        requirePositiveId(attendanceId, "attendanceId");
        String sql = "SELECT " + ATTENDANCE_COLUMNS + " FROM attendance WHERE attendance_id = ?";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, attendanceId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? readAttendance(resultSet) : null;
            }
        }
    }

    /** Returns all attendance records for a session. */
    public List<Attendance> getAttendanceBySession(long sessionId) throws SQLException {
        requirePositiveId(sessionId, "sessionId");
        return getAttendanceList("SELECT " + ATTENDANCE_COLUMNS
                + " FROM attendance WHERE session_id = ? ORDER BY attendance_id", sessionId);
    }

    /** Returns a session roster only for its assigned teacher. */
    public List<Attendance> getAttendanceBySessionForTeacher(long sessionId, long teacherId) throws SQLException {
        requirePositiveId(sessionId, "sessionId");
        requirePositiveId(teacherId, "teacherId");
        String sql = "SELECT a." + ATTENDANCE_COLUMNS.replace(", ", ", a.")
                + " FROM attendance a JOIN sessions s ON s.session_id=a.session_id "
                + "WHERE a.session_id=? AND s.teacher_id=? ORDER BY a.attendance_id";
        try (Connection connection = DBConnection.getConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, sessionId); statement.setLong(2, teacherId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<Attendance> rows = new ArrayList<>();
                while (resultSet.next()) rows.add(readAttendance(resultSet));
                return rows;
            }
        }
    }

    /** Returns all attendance records for a student. */
    public List<Attendance> getAttendanceByStudent(long studentId) throws SQLException {
        requirePositiveId(studentId, "studentId");
        return getAttendanceList("SELECT " + ATTENDANCE_COLUMNS
                + " FROM attendance WHERE student_id = ? ORDER BY session_id, attendance_id", studentId);
    }

    /** Returns a student's record for one session, or {@code null} when absent. */
    public Attendance getAttendanceByStudentAndSession(long studentId, long sessionId) throws SQLException {
        requirePositiveId(studentId, "studentId");
        requirePositiveId(sessionId, "sessionId");
        String sql = "SELECT " + ATTENDANCE_COLUMNS
                + " FROM attendance WHERE student_id = ? AND session_id = ?";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, studentId);
            statement.setLong(2, sessionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? readAttendance(resultSet) : null;
            }
        }
    }

    /** Returns whether a student has an attendance record for the session. */
    public boolean hasAttendanceRecord(long studentId, long sessionId) throws SQLException {
        requirePositiveId(studentId, "studentId");
        requirePositiveId(sessionId, "sessionId");
        String sql = "SELECT 1 FROM attendance WHERE student_id = ? AND session_id = ?";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, studentId);
            statement.setLong(2, sessionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    /** Counts records for a session with the requested PRESENT or ABSENT status. */
    public long getAttendanceCountByStatus(long sessionId, String status) throws SQLException {
        requirePositiveId(sessionId, "sessionId");
        String normalizedStatus = normalizeStatus(status);
        String sql = "SELECT COUNT(*) FROM attendance WHERE session_id = ? AND status = ?";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, sessionId);
            statement.setString(2, normalizedStatus);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getLong(1) : 0;
            }
        }
    }

    private static List<Attendance> getAttendanceList(String sql, long id) throws SQLException {
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<Attendance> attendanceRecords = new ArrayList<>();
                while (resultSet.next()) {
                    attendanceRecords.add(readAttendance(resultSet));
                }
                return attendanceRecords;
            }
        }
    }

    private static Attendance readAttendance(ResultSet resultSet) throws SQLException {
        return new Attendance(
                resultSet.getLong("attendance_id"),
                resultSet.getLong("student_id"),
                resultSet.getLong("session_id"),
                resultSet.getString("status"),
                resultSet.getString("recorded_at"));
    }

    private static void requireStudentEnrolledInSessionCourse(Connection connection, long studentId, long sessionId)
            throws SQLException {
        long courseId;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT course_id FROM sessions WHERE session_id = ?")) {
            statement.setLong(1, sessionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new SQLException("The specified session does not exist.");
                }
                courseId = resultSet.getLong("course_id");
            }
        }

        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM student_courses WHERE student_id = ? AND course_id = ?")) {
            statement.setLong(1, studentId);
            statement.setLong(2, courseId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new SQLException("The student is not enrolled in the course associated with this session.");
                }
            }
        }
    }

    private static void requireOpenSession(Connection connection, long sessionId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT status FROM sessions WHERE session_id=?")) {
            statement.setLong(1, sessionId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) throw new SQLException("The specified session does not exist.");
                if (!"OPEN".equalsIgnoreCase(result.getString(1)))
                    throw new IllegalStateException("This session is CLOSED. Attendance is read-only.");
            }
        }
    }

    private static String findRecordedAt(Connection connection, long attendanceId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT recorded_at FROM attendance WHERE attendance_id = ?")) {
            statement.setLong(1, attendanceId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getString("recorded_at") : null;
            }
        }
    }

    private static long readLastInsertId(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT last_insert_rowid()");
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("SQLite did not return the generated attendance ID.");
            }
            return resultSet.getLong(1);
        }
    }

    private static String normalizeStatus(String status) {
        if (status == null) {
            throw new IllegalArgumentException("Attendance status must be PRESENT or ABSENT.");
        }
        String normalizedStatus = status.trim().toUpperCase(Locale.ROOT);
        if (!normalizedStatus.equals("PRESENT") && !normalizedStatus.equals("ABSENT")) {
            throw new IllegalArgumentException("Attendance status must be PRESENT or ABSENT.");
        }
        return normalizedStatus;
    }

    private static void validateAttendance(Attendance attendance, boolean includeAttendanceId) {
        if (includeAttendanceId) {
            requirePositiveId(attendance.getAttendanceId(), "attendanceId");
        }
        requirePositiveId(attendance.getStudentId(), "studentId");
        requirePositiveId(attendance.getSessionId(), "sessionId");
        normalizeStatus(attendance.getStatus());
    }

    private static String nonblankOrNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static void requirePositiveId(long id, String fieldName) {
        if (id <= 0) {
            throw new IllegalArgumentException(fieldName + " must be a positive database ID.");
        }
    }

    private static void rollback(Connection connection, Exception originalException) {
        try {
            connection.rollback();
        } catch (SQLException rollbackException) {
            originalException.addSuppressed(rollbackException);
        }
    }

    private static SQLException translateAttendanceException(SQLException exception) {
        String message = exception.getMessage();
        if (message == null) {
            return exception;
        }
        String lowercaseMessage = message.toLowerCase(Locale.ROOT);
        if (lowercaseMessage.contains("unique constraint failed: attendance.student_id")) {
            return new SQLException("An attendance record already exists for this student and session.", exception);
        }
        if (lowercaseMessage.contains("foreign key constraint failed")) {
            return new SQLException("The attendance record references a missing student or session.", exception);
        }
        return exception;
    }
}
