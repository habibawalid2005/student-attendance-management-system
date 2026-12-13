package database;

import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import models.Teacher;

/** Standalone integration test for Admin and Teacher authentication. */
public final class AdminAuthenticatorTest {
    private AdminAuthenticatorTest() {
    }

    public static void main(String[] args) throws Exception {
        TeacherDAO teacherDAO = new TeacherDAO();
        String token = UUID.randomUUID().toString().replace("-", "");
        String teacherUsername = "auth_teacher_" + token;
        String teacherPassword = "Teacher-auth-" + token;
        String adminUsername = "auth_admin_" + token;
        String adminPassword = "Admin-auth-" + token;
        Teacher teacher = new Teacher(0, "Auth Test Teacher " + token, "auth." + token + "@example.test",
                "+20 111 000 0000", "Testing", teacherUsername, teacherPassword);

        try {
            teacherDAO.addTeacher(teacher);
            String adminPasswordHash = hashPassword(adminPassword);
            require(PasswordHashVerifier.verify(adminPassword, adminPasswordHash),
                    "PasswordHasher output should verify the original password");
            require(!PasswordHashVerifier.verify("wrong-" + token, adminPasswordHash),
                    "PasswordHashVerifier should reject a different password");
            AdminAuthenticator authenticator = new AdminAuthenticator(
                    Map.of(
                            AdminAuthenticator.ADMIN_USERNAME_ENV, adminUsername,
                            AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV, adminPasswordHash),
                    teacherDAO);

            AdminAuthenticator.AuthenticatedUser authenticatedTeacher =
                    authenticator.authenticate(teacherUsername, teacherPassword);
            require(authenticatedTeacher != null
                    && authenticatedTeacher.role() == AdminAuthenticator.Role.TEACHER,
                    "valid teacher credentials should produce the TEACHER role");
            require(authenticatedTeacher.teacherId() == teacher.getTeacherId(),
                    "teacher authentication should identify the teacher record");
            require(authenticator.authenticate(teacherUsername, "wrong-password") == null,
                    "invalid teacher password should be rejected");

            AdminAuthenticator.AuthenticatedUser authenticatedAdmin =
                    authenticator.authenticate(adminUsername, adminPassword);
            require(authenticatedAdmin != null && authenticatedAdmin.role() == AdminAuthenticator.Role.ADMIN,
                    "valid configured Admin credentials should produce the ADMIN role");
            require(authenticatedAdmin.teacherId() == null,
                    "Admin authentication should not require a teacher record");
            require(authenticator.authenticate(adminUsername, "wrong-password") == null,
                    "invalid Admin password should be rejected");
            require(authenticator.authenticate("missing_" + token, adminPassword) == null,
                    "unknown usernames should be rejected");
            require(authenticator.isAdminConfigured(), "both Admin environment settings should enable Admin login");

            AdminAuthenticator unconfigured = new AdminAuthenticator(Map.of(), teacherDAO);
            require(!unconfigured.isAdminConfigured(), "Admin login should be disabled when no settings are present");
            require(unconfigured.authenticate(adminUsername, adminPassword) == null,
                    "no default Admin credentials should exist");

            System.out.println("AdminAuthenticator integration checks passed.");
        } finally {
            for (Teacher leftover : teacherDAO.searchTeachers(token)) {
                teacherDAO.deleteTeacher(leftover.getTeacherId());
            }
        }
    }

    private static String hashPassword(String password) throws GeneralSecurityException {
        return PasswordHasher.hash(password);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
