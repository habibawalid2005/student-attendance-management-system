package database;

import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import models.Teacher;

/** JDBC data access and authentication for the teachers table. */
public class TeacherDAO {
    private static final String TEACHER_COLUMNS = "teacher_id, name, email, phone, department, username, password_hash";

    /** Inserts a teacher, hashes the supplied password, and sets the generated ID. */
    public void addTeacher(Teacher teacher) throws SQLException {
        Objects.requireNonNull(teacher, "teacher must not be null");
        String passwordHash = hashPassword(teacher.getPassword());
        String sql = "INSERT INTO teachers (name, email, phone, department, username, password_hash) "
                + "VALUES (?, ?, ?, ?, ?, ?)";

        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, teacher.getName());
            statement.setString(2, teacher.getEmail());
            statement.setString(3, teacher.getPhone());
            statement.setString(4, teacher.getDepartment());
            statement.setString(5, teacher.getUsername());
            statement.setString(6, passwordHash);
            statement.executeUpdate();

            try (ResultSet generatedKeys = statement.getGeneratedKeys()) {
                teacher.setTeacherId(generatedKeys.next()
                        ? generatedKeys.getLong(1)
                        : readLastInsertId(connection));
            }
            teacher.setPassword(passwordHash);
        } catch (SQLException exception) {
            throw translateDuplicateAccount(exception);
        }
    }

    /** Updates a teacher and retains the current hash when no password is supplied. */
    public void updateTeacher(Teacher teacher) throws SQLException {
        Objects.requireNonNull(teacher, "teacher must not be null");
        if (teacher.getTeacherId() <= 0) {
            throw new IllegalArgumentException("A persisted teacher ID is required for update.");
        }

        String sql = "UPDATE teachers SET name = ?, email = ?, phone = ?, department = ?, "
                + "username = ?, password_hash = ? WHERE teacher_id = ?";
        try (Connection connection = DBConnection.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                String currentPasswordHash = findPasswordHash(connection, teacher.getTeacherId());
                if (currentPasswordHash == null) {
                    throw new SQLException("No teacher found with ID " + teacher.getTeacherId() + '.');
                }

                String submittedPassword = teacher.getPassword();
                String passwordHash = submittedPassword == null || submittedPassword.isBlank()
                        || submittedPassword.equals(currentPasswordHash)
                                ? currentPasswordHash
                                : hashPassword(submittedPassword);

                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setString(1, teacher.getName());
                    statement.setString(2, teacher.getEmail());
                    statement.setString(3, teacher.getPhone());
                    statement.setString(4, teacher.getDepartment());
                    statement.setString(5, teacher.getUsername());
                    statement.setString(6, passwordHash);
                    statement.setLong(7, teacher.getTeacherId());
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("Teacher update did not affect exactly one row.");
                    }
                }
                connection.commit();
                teacher.setPassword(passwordHash);
            } catch (SQLException exception) {
                rollback(connection, exception);
                throw translateDuplicateAccount(exception);
            } catch (RuntimeException exception) {
                rollback(connection, exception);
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    /** Deletes a teacher by ID; referenced teachers are protected by foreign keys. */
    public void deleteTeacher(long teacherId) throws SQLException {
        String sql = "DELETE FROM teachers WHERE teacher_id = ?";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, teacherId);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("No teacher found with ID " + teacherId + '.');
            }
        }
    }

    /** Returns all teachers ordered by ID. Password values are stored hashes. */
    public List<Teacher> getAllTeachers() throws SQLException {
        String sql = "SELECT " + TEACHER_COLUMNS + " FROM teachers ORDER BY teacher_id";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            return readTeachers(resultSet);
        }
    }

    /** Returns a teacher by ID, or {@code null} when not found. */
    public Teacher getTeacherById(long teacherId) throws SQLException {
        String sql = "SELECT " + TEACHER_COLUMNS + " FROM teachers WHERE teacher_id = ?";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, teacherId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? readTeacher(resultSet) : null;
            }
        }
    }

    /** Searches teacher name, email, phone, department, and username. */
    public List<Teacher> searchTeachers(String keyword) throws SQLException {
        String sql = "SELECT " + TEACHER_COLUMNS + " FROM teachers WHERE "
                + "instr(lower(name), lower(?)) > 0 OR instr(lower(email), lower(?)) > 0 OR "
                + "instr(lower(phone), lower(?)) > 0 OR instr(lower(department), lower(?)) > 0 OR "
                + "instr(lower(username), lower(?)) > 0 ORDER BY name COLLATE NOCASE, teacher_id";
        String searchTerm = keyword == null ? "" : keyword.trim();

        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int parameter = 1; parameter <= 5; parameter++) {
                statement.setString(parameter, searchTerm);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                return readTeachers(resultSet);
            }
        }
    }

    /** Authenticates by username and password, returning null for invalid credentials. */
    public Teacher authenticateTeacher(String username, String password) throws SQLException {
        if (username == null || password == null) {
            return null;
        }
        String sql = "SELECT " + TEACHER_COLUMNS + " FROM teachers WHERE username = ?";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return null;
                }
                Teacher teacher = readTeacher(resultSet);
                try {
                    return PasswordHashVerifier.verify(password, teacher.getPassword()) ? teacher : null;
                } catch (GeneralSecurityException exception) {
                    throw new SQLException("Could not verify the teacher password.", exception);
                }
            }
        }
    }

    private static List<Teacher> readTeachers(ResultSet resultSet) throws SQLException {
        List<Teacher> teachers = new ArrayList<>();
        while (resultSet.next()) {
            teachers.add(readTeacher(resultSet));
        }
        return teachers;
    }

    private static Teacher readTeacher(ResultSet resultSet) throws SQLException {
        return new Teacher(
                resultSet.getLong("teacher_id"),
                resultSet.getString("name"),
                resultSet.getString("email"),
                resultSet.getString("phone"),
                resultSet.getString("department"),
                resultSet.getString("username"),
                resultSet.getString("password_hash"));
    }

    private static String findPasswordHash(Connection connection, long teacherId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT password_hash FROM teachers WHERE teacher_id = ?")) {
            statement.setLong(1, teacherId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getString("password_hash") : null;
            }
        }
    }

    private static long readLastInsertId(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT last_insert_rowid()");
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("SQLite did not return the generated teacher ID.");
            }
            return resultSet.getLong(1);
        }
    }

    private static String hashPassword(String password) throws SQLException {
        try {
            return PasswordHasher.hash(password);
        } catch (GeneralSecurityException exception) {
            throw new SQLException("Could not securely hash the teacher password.", exception);
        }
    }

    private static SQLException translateDuplicateAccount(SQLException exception) {
        String message = exception.getMessage();
        if (message != null && message.toLowerCase().contains("unique constraint failed: teachers.")) {
            return new SQLException("A teacher with this email or username already exists.", exception);
        }
        return exception;
    }

    private static void rollback(Connection connection, Exception originalException) {
        try {
            connection.rollback();
        } catch (SQLException rollbackException) {
            originalException.addSuppressed(rollbackException);
        }
    }
}
