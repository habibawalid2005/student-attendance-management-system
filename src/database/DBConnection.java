package database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** Provides connections to the application's local SQLite database. */
public final class DBConnection {
    private static final String DATABASE_PATH_PROPERTY = "sas.database.path";

    private DBConnection() {
    }

    /**
     * Opens the local database and enables SQLite foreign-key enforcement for
     * this connection.
     *
     * @return an open SQLite connection; the caller must close it
     * @throws SQLException if the database cannot be opened or configured
     */
    public static Connection getConnection() throws SQLException {
        String configuredPath = System.getProperty(DATABASE_PATH_PROPERTY);
        Path databaseFile = configuredPath == null || configuredPath.isBlank()
                ? Path.of("database", "attendance.db")
                : Path.of(configuredPath);
        Path absoluteDatabaseFile = databaseFile.toAbsolutePath();
        try {
            Files.createDirectories(absoluteDatabaseFile.getParent());
        } catch (IOException exception) {
            throw new SQLException("Could not create the local database directory.", exception);
        }

        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + absoluteDatabaseFile);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            return connection;
        } catch (SQLException exception) {
            connection.close();
            throw exception;
        }
    }
}
