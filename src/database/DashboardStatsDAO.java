package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Reads the dashboard's aggregate counts from the local SQLite database. */
public final class DashboardStatsDAO {
    private static final String STATISTICS_SQL = "SELECT "
            + "(SELECT COUNT(*) FROM students) AS total_students, "
            + "(SELECT COUNT(*) FROM teachers) AS total_teachers, "
            + "(SELECT COUNT(*) FROM courses) AS total_courses, "
            + "(SELECT COUNT(*) FROM sessions) AS total_sessions";

    public Statistics getStatistics() throws SQLException {
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(STATISTICS_SQL);
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("The database did not return dashboard statistics.");
            }
            return new Statistics(
                    resultSet.getLong("total_students"),
                    resultSet.getLong("total_teachers"),
                    resultSet.getLong("total_courses"),
                    resultSet.getLong("total_sessions"));
        }
    }

    public record Statistics(long totalStudents, long totalTeachers, long totalCourses, long totalSessions) {
    }
}
