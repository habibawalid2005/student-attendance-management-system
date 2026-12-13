package database;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import models.Teacher;

/** Standalone integration check for teacher CRUD and credential handling. */
public final class TeacherDAOTest {
    private TeacherDAOTest() {
    }

    public static void main(String[] args) throws Exception {
        TeacherDAO dao = new TeacherDAO();
        String token = UUID.randomUUID().toString().replace("-", "");
        String username = "teacher_test_" + token;
        String email = "teacher." + token + "@example.test";
        String initialPassword = "Teacher-pass-" + token;
        Teacher teacher = new Teacher(0, "DAO Test Teacher " + token, email, "+20 111 000 0000",
                "Testing", username, initialPassword);

        try {
            dao.addTeacher(teacher);
            require(teacher.getTeacherId() > 0, "addTeacher should set a generated ID");
            require(teacher.getPassword() != null && !teacher.getPassword().equals(initialPassword),
                    "addTeacher must replace plaintext with a password hash");
            require(teacher.getPassword().startsWith("$pbkdf2-sha256$"), "teacher password should use the hasher format");

            Teacher retrieved = dao.getTeacherById(teacher.getTeacherId());
            require(retrieved != null, "getTeacherById should retrieve the inserted row");
            require(retrieved.getName().equals(teacher.getName()), "retrieved teacher name should match");
            require(retrieved.getPassword().equals(teacher.getPassword()), "retrieved password should be the stored hash");
            require(dao.getAllTeachers().stream().anyMatch(item -> item.getTeacherId() == teacher.getTeacherId()),
                    "getAllTeachers should include the inserted row");
            require(dao.searchTeachers(token).stream().anyMatch(item -> item.getTeacherId() == teacher.getTeacherId()),
                    "searchTeachers should find the test row");

            require(dao.authenticateTeacher(username, initialPassword) != null,
                    "authenticateTeacher should accept the correct password");
            require(dao.authenticateTeacher(username, "wrong-password") == null,
                    "authenticateTeacher should reject an incorrect password");
            require(dao.authenticateTeacher("missing_" + token, initialPassword) == null,
                    "authenticateTeacher should reject an unknown username");

            String existingHash = retrieved.getPassword();
            retrieved.setName("Updated DAO Test Teacher " + token);
            retrieved.setPassword(null);
            dao.updateTeacher(retrieved);
            Teacher updated = dao.getTeacherById(teacher.getTeacherId());
            require(updated.getName().equals("Updated DAO Test Teacher " + token), "updateTeacher should save profile changes");
            require(updated.getPassword().equals(existingHash), "updateTeacher should preserve an omitted password");

            expectDuplicate(() -> dao.addTeacher(new Teacher(0, "Duplicate Email", email, "+20 222 000 0000",
                    "Testing", "other_" + token, "Other-pass-" + token)));
            expectDuplicate(() -> dao.addTeacher(new Teacher(0, "Duplicate Username", "other." + token + "@example.test",
                    "+20 333 000 0000", "Testing", username, "Other-pass-" + token)));

            String replacementPassword = "Replacement-pass-" + token;
            updated.setPassword(replacementPassword);
            dao.updateTeacher(updated);
            require(dao.authenticateTeacher(username, initialPassword) == null,
                    "the previous password should stop authenticating after password change");
            require(dao.authenticateTeacher(username, replacementPassword) != null,
                    "the replacement password should authenticate");

            dao.deleteTeacher(teacher.getTeacherId());
            require(dao.getTeacherById(teacher.getTeacherId()) == null, "deleteTeacher should remove the row");
            System.out.println("TeacherDAO integration checks passed.");
        } finally {
            cleanupByUsername(dao, username);
        }
    }

    private static void cleanupByUsername(TeacherDAO dao, String username) throws SQLException {
        for (Teacher leftover : dao.searchTeachers(username)) {
            dao.deleteTeacher(leftover.getTeacherId());
        }
    }

    private static void expectDuplicate(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected a duplicate email or username to be rejected.");
        } catch (SQLException expected) {
            require(expected.getMessage().contains("already exists"),
                    "duplicate account error should explain the unique-value conflict");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws Exception;
    }
}
