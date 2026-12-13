package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Read-only aggregation queries for course attendance reports. */
public final class ReportDAO {
    /**
     * Calculates one row per student enrolled in a course for the date range.
     * Only CLOSED sessions enter the denominator. Missing attendance is surfaced
     * as a separate count and is not converted to PRESENT or ABSENT.
     */
    public ReportData generateCourseReport(long courseId, LocalDate startDate, LocalDate endDate)
            throws SQLException {
        requirePositiveId(courseId);
        Objects.requireNonNull(startDate, "startDate must not be null");
        Objects.requireNonNull(endDate, "endDate must not be null");
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date must be on or after start date.");
        }

        String sessionCountSql = "SELECT COUNT(*) FROM sessions WHERE course_id = ? "
                + "AND upper(status) = 'CLOSED' AND date(session_date) BETWEEN date(?) AND date(?)";
        String reportSql = "WITH closed_sessions AS ("
                + "SELECT session_id FROM sessions WHERE course_id = ? AND upper(status) = 'CLOSED' "
                + "AND date(session_date) BETWEEN date(?) AND date(?)"
                + "), session_total AS (SELECT COUNT(*) AS total_sessions FROM closed_sessions) "
                + "SELECT s.student_id, s.name, session_total.total_sessions, "
                + "COALESCE(SUM(CASE WHEN cs.session_id IS NOT NULL AND upper(a.status) = 'PRESENT' "
                + "THEN 1 ELSE 0 END), 0) AS present_count, "
                + "COALESCE(SUM(CASE WHEN cs.session_id IS NOT NULL AND upper(a.status) = 'ABSENT' "
                + "THEN 1 ELSE 0 END), 0) AS absent_count, "
                + "CASE WHEN session_total.total_sessions > 0 THEN "
                + "COALESCE(SUM(CASE WHEN cs.session_id IS NOT NULL AND upper(a.status) = 'ABSENT' "
                + "THEN 1 ELSE 0 END), 0) * 100.0 / session_total.total_sessions ELSE 0.0 END "
                + "AS absence_percentage "
                + "FROM student_courses sc JOIN students s ON s.student_id = sc.student_id "
                + "CROSS JOIN session_total "
                + "LEFT JOIN attendance a ON a.student_id = s.student_id "
                + "LEFT JOIN closed_sessions cs ON cs.session_id = a.session_id "
                + "WHERE sc.course_id = ? GROUP BY s.student_id, s.name, session_total.total_sessions "
                + "ORDER BY s.name COLLATE NOCASE, s.student_id";

        try (Connection connection = DBConnection.getConnection()) {
            long closedSessionCount;
            try (PreparedStatement statement = connection.prepareStatement(sessionCountSql)) {
                statement.setLong(1, courseId);
                statement.setString(2, startDate.toString());
                statement.setString(3, endDate.toString());
                try (ResultSet resultSet = statement.executeQuery()) {
                    closedSessionCount = resultSet.next() ? resultSet.getLong(1) : 0;
                }
            }

            List<StudentReport> rows = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(reportSql)) {
                statement.setLong(1, courseId);
                statement.setString(2, startDate.toString());
                statement.setString(3, endDate.toString());
                statement.setLong(4, courseId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        long total = resultSet.getLong("total_sessions");
                        long present = resultSet.getLong("present_count");
                        long absent = resultSet.getLong("absent_count");
                        long missing = Math.max(0, total - present - absent);
                        rows.add(new StudentReport(resultSet.getLong("student_id"),
                                resultSet.getString("name"), total, present, absent, missing,
                                resultSet.getDouble("absence_percentage")));
                    }
                }
            }
            return new ReportData(courseId, startDate, endDate, closedSessionCount, List.copyOf(rows));
        }
    }

    private static void requirePositiveId(long courseId) {
        if (courseId <= 0) throw new IllegalArgumentException("courseId must be a positive database ID.");
    }

    public record StudentReport(long studentId, String studentName, long totalSessions,
            long presentCount, long absentCount, long missingRecords, double absencePercentage) {
    }

    public record ReportData(long courseId, LocalDate startDate, LocalDate endDate,
            long closedSessionCount, List<StudentReport> students) {
    }
}
