package database;

import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Data access for Admin accounts stored in the local SQLite database. */
public final class AdminDAO {
    /** Creates the first Admin only when the database has no Admin accounts. */
    public long createFirstAdmin(String username, String password) throws SQLException {
        String normalizedUsername = normalizeUsername(username);
        final String passwordHash;
        try {
            passwordHash = PasswordHasher.hash(password);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new SQLException("Could not create the Admin account.", exception);
        }

        try (Connection connection = DBConnection.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO admins (username, password_hash) "
                                + "SELECT ?, ? WHERE NOT EXISTS (SELECT 1 FROM admins)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    statement.setString(1, normalizedUsername);
                    statement.setString(2, passwordHash);
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("An Admin account already exists; first-time setup is closed.");
                    }
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        long id = keys.next() ? keys.getLong(1) : lastInsertId(connection);
                        connection.commit();
                        return id;
                    }
                }
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        } catch (SQLException exception) {
            throw translateDuplicateUsername(exception);
        }
    }

    /** Adds an Admin account after setup, hashing the supplied password before storage. */
    long addAdmin(String username, String password) throws SQLException {
        String normalizedUsername = normalizeUsername(username);
        final String passwordHash;
        try {
            passwordHash = PasswordHasher.hash(password);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new SQLException("Could not create the Admin account.", exception);
        }
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO admins (username, password_hash) VALUES (?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, normalizedUsername);
            statement.setString(2, passwordHash);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : lastInsertId(connection);
            }
        } catch (SQLException exception) {
            throw translateDuplicateUsername(exception);
        }
    }

    /** Deletes an Admin account by username. */
    void deleteAdmin(String username) throws SQLException {
        String normalizedUsername = normalizeUsername(username);
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement("DELETE FROM admins WHERE username = ?")) {
            statement.setString(1, normalizedUsername);
            statement.executeUpdate();
        }
    }

    /** Returns whether at least one Admin account is present. */
    public boolean hasAdmins() throws SQLException {
        try (Connection connection = DBConnection.getConnection()) {
            return countAdmins(connection) != 0;
        }
    }

    /** Verifies an Admin password and returns the persisted username, or null. */
    public String authenticate(String username, String password) throws SQLException {
        String normalizedUsername = normalizeUsernameOrNull(username);
        if (normalizedUsername == null || password == null || password.isBlank()) return null;
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT password_hash FROM admins WHERE username = ?")) {
            statement.setString(1, normalizedUsername);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return null;
                try {
                    return PasswordHashVerifier.verify(password, result.getString("password_hash"))
                            ? normalizedUsername : null;
                } catch (GeneralSecurityException exception) {
                    throw new SQLException("Could not verify Admin credentials.", exception);
                }
            }
        }
    }

    private static long countAdmins(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("SELECT count(*) FROM admins")) {
            return result.next() ? result.getLong(1) : 0;
        }
    }

    private static long lastInsertId(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("SELECT last_insert_rowid()")) {
            if (!result.next()) throw new SQLException("SQLite did not return an Admin ID.");
            return result.getLong(1);
        }
    }

    private static String normalizeUsername(String username) throws SQLException {
        String value = normalizeUsernameOrNull(username);
        if (value == null) throw new SQLException("A nonblank Admin username is required.");
        return value;
    }

    private static String normalizeUsernameOrNull(String username) {
        return username == null || username.isBlank() ? null : username.trim();
    }

    private static SQLException translateDuplicateUsername(SQLException exception) {
        if (exception.getMessage() != null && exception.getMessage().toLowerCase().contains("unique")) {
            return new SQLException("That Admin username is already in use.", exception);
        }
        return exception;
    }
}
