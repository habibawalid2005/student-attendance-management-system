package database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Creates the attendance schema and migrates older database layouts. */
public final class DatabaseInitializer {
    private static final List<String> TABLES = List.of(
            "CREATE TABLE IF NOT EXISTS students (student_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "name TEXT NOT NULL, email TEXT NOT NULL UNIQUE, phone TEXT NOT NULL, "
                    + "department TEXT NOT NULL, enrollment_year INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS teachers (teacher_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "name TEXT NOT NULL, email TEXT NOT NULL UNIQUE, phone TEXT NOT NULL, "
                    + "department TEXT NOT NULL, username TEXT NOT NULL UNIQUE, password_hash TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS admins (admin_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "username TEXT NOT NULL UNIQUE, password_hash TEXT NOT NULL, "
                    + "created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)",
            "CREATE TABLE IF NOT EXISTS courses (course_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "course_code TEXT NOT NULL UNIQUE, course_name TEXT NOT NULL, description TEXT, credit_hours INTEGER)",
            "CREATE TABLE IF NOT EXISTS course_teachers (assignment_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "course_id INTEGER NOT NULL REFERENCES courses(course_id), "
                    + "teacher_id INTEGER NOT NULL REFERENCES teachers(teacher_id), UNIQUE(course_id, teacher_id))",
            "CREATE TABLE IF NOT EXISTS student_courses (student_course_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "student_id INTEGER NOT NULL REFERENCES students(student_id), "
                    + "course_id INTEGER NOT NULL REFERENCES courses(course_id), "
                    + "enrolled_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE(student_id, course_id))",
            "CREATE TABLE IF NOT EXISTS sessions (session_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "course_id INTEGER NOT NULL, teacher_id INTEGER NOT NULL, session_date TEXT NOT NULL, "
                    + "start_time TEXT NOT NULL, end_time TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'OPEN' "
                    + "CHECK(status IN ('OPEN','CLOSED')), "
                    + "FOREIGN KEY(course_id, teacher_id) REFERENCES course_teachers(course_id, teacher_id))",
            "CREATE TABLE IF NOT EXISTS attendance (attendance_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "student_id INTEGER NOT NULL REFERENCES students(student_id), "
                    + "session_id INTEGER NOT NULL REFERENCES sessions(session_id), "
                    + "status TEXT NOT NULL CHECK(status IN ('PRESENT','ABSENT')), "
                    + "recorded_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE(student_id, session_id))");

    private static final List<String> INDEXES = List.of(
            "CREATE INDEX IF NOT EXISTS idx_course_teachers_teacher_id ON course_teachers(teacher_id)",
            "CREATE INDEX IF NOT EXISTS idx_student_courses_course_id ON student_courses(course_id)",
            "CREATE INDEX IF NOT EXISTS idx_sessions_course_id ON sessions(course_id)",
            "CREATE INDEX IF NOT EXISTS idx_sessions_teacher_id ON sessions(teacher_id)",
            "CREATE INDEX IF NOT EXISTS idx_attendance_session_id ON attendance(session_id)");

    private DatabaseInitializer() { }

    /** Creates the schema or transactionally upgrades older schemas after making a backup. */
    public static void initializeDatabase() throws SQLException {
        try (Connection connection = DBConnection.getConnection()) {
            boolean existingSchema = tableExists(connection, "students");
            boolean legacyMigration = existingSchema && requiresLegacyMigration(connection);
            boolean adminMigration = existingSchema && !tableExists(connection, "admins");
            if (legacyMigration) {
                createMigrationBackup(connection);
                migrateLegacySchema(connection);
            } else {
                if (adminMigration) createMigrationBackup(connection);
                List<String> initialTables = adminMigration
                        ? java.util.stream.IntStream.range(0, TABLES.size())
                                .filter(index -> index != 2).mapToObj(TABLES::get).toList()
                        : TABLES;
                executeAll(connection, initialTables);
                executeAll(connection, INDEXES);
            }
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                executeAll(connection, List.of(TABLES.get(2)));
                try (Statement statement = connection.createStatement()) {
                    statement.execute("PRAGMA user_version = 3");
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    private static boolean requiresLegacyMigration(Connection connection) throws SQLException {
        return hasColumn(connection, "students", "username")
                || (tableExists(connection, "teachers") && hasColumn(connection, "teachers", "password")
                        && !hasColumn(connection, "teachers", "password_hash"))
                || (tableExists(connection, "sessions") && hasColumn(connection, "sessions", "qr_token"))
                || (tableExists(connection, "attendance") && hasColumn(connection, "attendance", "ip_address"));
    }

    /** Creates a consistent SQLite snapshot before an automatic legacy-schema migration. */
    private static void createMigrationBackup(Connection connection) throws SQLException {
        Path directory = Path.of("database", "backups").toAbsolutePath();
        try {
            Files.createDirectories(directory);
        } catch (IOException exception) {
            throw new SQLException("Could not create the database backup directory; migration was not started.", exception);
        }
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
        Path backup = directory.resolve("attendance-pre-migration-" + stamp + ".db");
        String escaped = backup.toString().replace("'", "''");
        try (Statement statement = connection.createStatement()) {
            statement.execute("VACUUM INTO '" + escaped + "'");
        } catch (SQLException exception) {
            throw new SQLException("Could not create a SQLite backup; migration was not started.", exception);
        }
    }

    static void migrateLegacySchema(Connection connection) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = OFF");
            connection.setAutoCommit(false);
            statement.execute("CREATE TABLE students_new (student_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "name TEXT NOT NULL, email TEXT NOT NULL UNIQUE, phone TEXT NOT NULL, "
                    + "department TEXT NOT NULL, enrollment_year INTEGER NOT NULL)");
            statement.execute("CREATE TABLE teachers_new (teacher_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "name TEXT NOT NULL, email TEXT NOT NULL UNIQUE, phone TEXT NOT NULL, "
                    + "department TEXT NOT NULL, username TEXT NOT NULL UNIQUE, password_hash TEXT NOT NULL)");
            statement.execute(TABLES.get(2));
            statement.execute("CREATE TABLE courses_new (course_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "course_code TEXT NOT NULL UNIQUE, course_name TEXT NOT NULL, description TEXT, credit_hours INTEGER)");
            statement.execute("CREATE TABLE course_teachers_new (assignment_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "course_id INTEGER NOT NULL REFERENCES courses(course_id), "
                    + "teacher_id INTEGER NOT NULL REFERENCES teachers(teacher_id), UNIQUE(course_id, teacher_id))");
            statement.execute("CREATE TABLE student_courses_new (student_course_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "student_id INTEGER NOT NULL REFERENCES students(student_id), "
                    + "course_id INTEGER NOT NULL REFERENCES courses(course_id), "
                    + "enrolled_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE(student_id, course_id))");
            statement.execute("CREATE TABLE sessions_new (session_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "course_id INTEGER NOT NULL, teacher_id INTEGER NOT NULL, session_date TEXT NOT NULL, "
                    + "start_time TEXT NOT NULL, end_time TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'OPEN' "
                    + "CHECK(status IN ('OPEN','CLOSED')), "
                    + "FOREIGN KEY(course_id, teacher_id) REFERENCES course_teachers(course_id, teacher_id))");
            statement.execute("CREATE TABLE attendance_new (attendance_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "student_id INTEGER NOT NULL REFERENCES students(student_id), "
                    + "session_id INTEGER NOT NULL REFERENCES sessions(session_id), "
                    + "status TEXT NOT NULL CHECK(status IN ('PRESENT','ABSENT')), "
                    + "recorded_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE(student_id, session_id))");
            statement.execute("INSERT INTO students_new SELECT student_id,name,email,phone,department,enrollment_year FROM students");
            statement.execute("INSERT INTO teachers_new SELECT teacher_id,name,email,phone,department,username,password FROM teachers");
            statement.execute("INSERT INTO courses_new SELECT course_id,course_code,course_name,description,credit_hours FROM courses");
            statement.execute("INSERT INTO course_teachers_new SELECT assignment_id,course_id,teacher_id FROM course_teachers");
            statement.execute("INSERT INTO student_courses_new SELECT student_course_id,student_id,course_id,enrolled_at FROM student_courses");
            statement.execute("INSERT INTO sessions_new SELECT session_id,course_id,teacher_id,session_date,start_time,end_time,upper(status) FROM sessions");
            statement.execute("INSERT INTO attendance_new SELECT attendance_id,student_id,session_id,upper(status),recorded_at FROM attendance");
            for (String table : List.of("attendance", "sessions", "student_courses", "course_teachers",
                    "students", "teachers", "courses")) {
                statement.execute("DROP TABLE " + table);
            }
            for (String table : List.of("students", "teachers", "courses", "course_teachers",
                    "student_courses", "sessions", "attendance")) {
                statement.execute("ALTER TABLE " + table + "_new RENAME TO " + table);
            }
            executeAll(connection, INDEXES);
            connection.commit();
        } catch (SQLException | RuntimeException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }
        }
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery("PRAGMA foreign_key_check")) {
            if (result.next()) throw new SQLException("Database migration produced a foreign-key violation.");
        }
    }

    private static void executeAll(Connection connection, List<String> sqlStatements) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : sqlStatements) statement.execute(sql);
        }
    }

    private static boolean tableExists(Connection connection, String table) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?")) {
            statement.setString(1, table);
            try (ResultSet result = statement.executeQuery()) { return result.next(); }
        }
    }

    private static boolean hasColumn(Connection connection, String table, String column) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (result.next()) if (column.equalsIgnoreCase(result.getString("name"))) return true;
            return false;
        }
    }

    public static void main(String[] args) throws SQLException {
        initializeDatabase();
        System.out.println("Initialized the local attendance database.");
    }
}
