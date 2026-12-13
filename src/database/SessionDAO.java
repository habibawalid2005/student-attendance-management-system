package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import models.Session;

/** JDBC data access for scheduled class sessions. */
public class SessionDAO {
    private static final String COLUMNS = "session_id,course_id,teacher_id,session_date,start_time,end_time,status";

    public void createSession(Session session) throws SQLException {
        Objects.requireNonNull(session, "session must not be null");
        validate(session);
        String sql = "INSERT INTO sessions(course_id,teacher_id,session_date,start_time,end_time,status) VALUES(?,?,?,?,?,?)";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(statement, session);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                session.setSessionId(keys.next() ? keys.getLong(1) : lastId(connection));
            }
        } catch (SQLException exception) { throw translate(exception); }
    }

    public void updateSession(Session session) throws SQLException {
        Objects.requireNonNull(session, "session must not be null");
        requireId(session.getSessionId());
        validate(session);
        String sql = "UPDATE sessions SET course_id=?,teacher_id=?,session_date=?,start_time=?,end_time=?,status=? WHERE session_id=?";
        try (Connection connection = DBConnection.getConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, session);
            statement.setLong(7, session.getSessionId());
            if (statement.executeUpdate() != 1) throw new SQLException("No session found with ID " + session.getSessionId() + '.');
        } catch (SQLException exception) { throw translate(exception); }
    }

    public void deleteSession(long sessionId) throws SQLException {
        requireId(sessionId);
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement("DELETE FROM sessions WHERE session_id=?")) {
            statement.setLong(1, sessionId);
            if (statement.executeUpdate() != 1) throw new SQLException("No session found with ID " + sessionId + '.');
        } catch (SQLException exception) { throw translate(exception); }
    }

    public Session getSessionById(long id) throws SQLException {
        requireId(id);
        try (Connection connection = DBConnection.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "SELECT " + COLUMNS + " FROM sessions WHERE session_id=?")) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) { return result.next() ? read(result) : null; }
        }
    }

    public List<Session> getAllSessions() throws SQLException {
        return query("SELECT " + COLUMNS + " FROM sessions ORDER BY session_date,start_time,session_id", null);
    }

    public List<Session> getSessionsByCourse(long courseId) throws SQLException {
        requireId(courseId);
        return query("SELECT " + COLUMNS + " FROM sessions WHERE course_id=? ORDER BY session_date,start_time,session_id", courseId);
    }

    public List<Session> getSessionsByTeacher(long teacherId) throws SQLException {
        requireId(teacherId);
        return query("SELECT " + COLUMNS + " FROM sessions WHERE teacher_id=? ORDER BY session_date,start_time,session_id", teacherId);
    }

    public void updateSessionStatus(long sessionId, String status) throws SQLException {
        setStatus(sessionId, status, null);
    }

    /** Updates status only when the supplied teacher owns the session. */
    public void updateSessionStatusForTeacher(long sessionId, long teacherId, String status) throws SQLException {
        requireId(teacherId);
        if (!"CLOSED".equalsIgnoreCase(status))
            throw new SecurityException("Teachers may close their sessions but may not reopen them.");
        setStatus(sessionId, status, teacherId);
    }

    private void setStatus(long sessionId, String status, Long teacherId) throws SQLException {
        requireId(sessionId);
        String normalized = normalizeStatus(status);
        String sql = "UPDATE sessions SET status=? WHERE session_id=?" + (teacherId == null ? "" : " AND teacher_id=?");
        try (Connection connection = DBConnection.getConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalized);
            statement.setLong(2, sessionId);
            if (teacherId != null) statement.setLong(3, teacherId);
            if (statement.executeUpdate() != 1) throw new SQLException("Session was not found or is not assigned to this teacher.");
        }
    }

    private static List<Session> query(String sql, Long id) throws SQLException {
        try (Connection connection = DBConnection.getConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            if (id != null) statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) { return readAll(result); }
        }
    }

    private static List<Session> readAll(ResultSet result) throws SQLException {
        List<Session> rows = new ArrayList<>();
        while (result.next()) rows.add(read(result));
        return rows;
    }

    private static Session read(ResultSet result) throws SQLException {
        return new Session(result.getLong("session_id"), result.getLong("course_id"), result.getLong("teacher_id"),
                result.getString("session_date"), result.getString("start_time"), result.getString("end_time"), result.getString("status"));
    }

    private static void bind(PreparedStatement statement, Session session) throws SQLException {
        statement.setLong(1, session.getCourseId());
        statement.setLong(2, session.getTeacherId());
        statement.setString(3, session.getSessionDate());
        statement.setString(4, session.getStartTime());
        statement.setString(5, session.getEndTime());
        statement.setString(6, normalizeStatus(session.getStatus()));
    }

    private static void validate(Session session) {
        requireId(session.getCourseId()); requireId(session.getTeacherId());
        try { LocalDate.parse(required(session.getSessionDate(), "sessionDate")); }
        catch (RuntimeException exception) { throw new IllegalArgumentException("Session date must use YYYY-MM-DD.", exception); }
        LocalTime start;
        LocalTime end;
        try {
            start = LocalTime.parse(required(session.getStartTime(), "startTime"));
            end = LocalTime.parse(required(session.getEndTime(), "endTime"));
        } catch (RuntimeException exception) { throw new IllegalArgumentException("Session times must use HH:MM format.", exception); }
        if (!end.isAfter(start)) throw new IllegalArgumentException("End time must be after start time.");
        normalizeStatus(session.getStatus());
    }

    private static String normalizeStatus(String status) {
        String value = required(status, "status").toUpperCase(java.util.Locale.ROOT);
        if (!value.equals("OPEN") && !value.equals("CLOSED")) throw new IllegalArgumentException("Session status must be OPEN or CLOSED.");
        return value;
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " must not be blank.");
        return value.trim();
    }

    private static void requireId(long id) { if (id <= 0) throw new IllegalArgumentException("Database ID must be positive."); }

    private static long lastId(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery("SELECT last_insert_rowid()")) {
            if (!result.next()) throw new SQLException("SQLite did not return the generated session ID.");
            return result.getLong(1);
        }
    }

    private static SQLException translate(SQLException exception) {
        String message = exception.getMessage();
        if (message != null && message.toLowerCase().contains("foreign key constraint failed"))
            return new SQLException("The selected teacher must be assigned to the selected course.", exception);
        return exception;
    }
}
