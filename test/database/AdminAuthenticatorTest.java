package database;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;
import models.Teacher;

/** Standalone integration test for first-time setup and Admin/Teacher authentication. */
public final class AdminAuthenticatorTest {
    private AdminAuthenticatorTest() { }

    public static void main(String[] args) throws Exception {
        String token = UUID.randomUUID().toString().replace("-", "");
        String adminUsername = "auth_admin_" + token;
        String adminPassword = "Admin-auth-" + token;
        String teacherUsername = "auth_teacher_" + token;
        String teacherPassword = "Teacher-auth-" + token;
        Path database = Files.createTempFile("sams-auth-", ".db");
        String originalPath = System.getProperty("sas.database.path");
        try {
            System.setProperty("sas.database.path", database.toString());
            DatabaseInitializer.initializeDatabase();
            AdminDAO adminDAO = new AdminDAO();
            require(!adminDAO.hasAdmins(), "a fresh database should offer first Admin setup");
            long adminId = adminDAO.createFirstAdmin(adminUsername, adminPassword);
            require(adminId > 0 && adminDAO.hasAdmins(), "first Admin account should be created");
            try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
                    Statement statement = connection.createStatement();
                    ResultSet result = statement.executeQuery("SELECT password_hash FROM admins WHERE admin_id=" + adminId)) {
                require(result.next(), "created Admin should be stored in SQLite");
                String storedHash = result.getString(1);
                require(!storedHash.equals(adminPassword) && storedHash.startsWith("$pbkdf2-sha256$"),
                        "Admin password must be stored only as a secure hash");
            }
            expectSqlFailure(() -> adminDAO.createFirstAdmin("another_" + token, "Another-" + token),
                    "first-time setup should close after the first account");
            expectSqlFailure(() -> adminDAO.addAdmin(adminUsername, "Duplicate-" + token),
                    "duplicate Admin username should be rejected");

            TeacherDAO teacherDAO = new TeacherDAO();
            Teacher teacher = new Teacher(0, "Auth Test Teacher " + token, "auth." + token + "@example.test",
                    "+20 111 000 0000", "Testing", teacherUsername, teacherPassword);
            teacherDAO.addTeacher(teacher);
            AdminAuthenticator firstRun = new AdminAuthenticator(adminDAO, teacherDAO);
            AdminAuthenticator.AuthenticatedUser authenticatedAdmin = firstRun.authenticate(adminUsername, adminPassword);
            require(authenticatedAdmin != null && authenticatedAdmin.role() == AdminAuthenticator.Role.ADMIN,
                    "valid persisted Admin credentials should produce the ADMIN role");
            require(authenticatedAdmin.teacherId() == null, "Admin authentication should not require a teacher row");
            require(firstRun.authenticate(adminUsername, "wrong-password") == null,
                    "incorrect Admin password should be rejected");
            AdminAuthenticator restarted = new AdminAuthenticator(new AdminDAO(), new TeacherDAO());
            AdminAuthenticator.AuthenticatedUser afterRestart = restarted.authenticate(adminUsername, adminPassword);
            require(afterRestart != null && afterRestart.role() == AdminAuthenticator.Role.ADMIN,
                    "Admin should authenticate after a fresh authenticator is created");

            AdminAuthenticator.AuthenticatedUser authenticatedTeacher = restarted.authenticate(teacherUsername, teacherPassword);
            require(authenticatedTeacher != null && authenticatedTeacher.role() == AdminAuthenticator.Role.TEACHER,
                    "valid Teacher credentials should continue to produce the TEACHER role");
            require(authenticatedTeacher.teacherId() == teacher.getTeacherId(),
                    "Teacher authentication should identify the teacher record");
            require(restarted.authenticate(teacherUsername, "wrong-password") == null,
                    "invalid Teacher password should be rejected");
            restarted.clearSession(afterRestart);
            restarted.clearSession(authenticatedTeacher);
            teacherDAO.deleteTeacher(teacher.getTeacherId());
            adminDAO.deleteAdmin(adminUsername);
            System.out.println("AdminAuthenticator integration checks passed.");
        } finally {
            if (originalPath == null) System.clearProperty("sas.database.path");
            else System.setProperty("sas.database.path", originalPath);
            Files.deleteIfExists(database);
        }
    }

    private static void expectSqlFailure(SqlAction action, String message) throws Exception {
        try {
            action.run();
            throw new AssertionError(message);
        } catch (java.sql.SQLException expected) { }
    }

    @FunctionalInterface private interface SqlAction { void run() throws Exception; }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
