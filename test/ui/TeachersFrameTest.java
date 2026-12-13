package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.CourseDAO;
import database.PasswordHasher;
import database.TeacherDAO;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import models.Course;
import models.Teacher;

/** Headless integration coverage for TeachersFrame's SQLite provider and role guard. */
public final class TeachersFrameTest {
    private TeachersFrameTest() {
    }

    public static void main(String[] args) throws Exception {
        TeacherDAO teacherDAO = new TeacherDAO();
        CourseDAO courseDAO = new CourseDAO();
        String token = UUID.randomUUID().toString().replace("-", "");
        String operationAdmin = "teachers_operation_admin_" + token;
        String operationPassword = "Operation-password-" + token;
        AdminAuthenticator operationAuthenticator = new AdminAuthenticator(Map.of(
                AdminAuthenticator.ADMIN_USERNAME_ENV, operationAdmin,
                AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV, PasswordHasher.hash(operationPassword)), teacherDAO);
        AuthenticatedUser operationUser = operationAuthenticator.authenticate(operationAdmin, operationPassword);
        TeachersFrame.SQLiteTeacherProvider provider =
                new TeachersFrame.SQLiteTeacherProvider(operationAuthenticator, operationUser, teacherDAO, courseDAO);
        String teacherPassword = "Initial-teacher-" + token;
        String replacementPassword = "Replacement-teacher-" + token;
        String adminUsername = "teachers_frame_admin_" + token;
        String adminPassword = "Admin-password-" + token;
        Teacher teacher = new Teacher(0, "Teachers Frame Test " + token,
                "teachers.frame." + token + "@example.test", "+20 111 000 0000", "Software",
                "teachers_frame_" + token, teacherPassword);
        Teacher removableTeacher = new Teacher(0, "Removable Teacher " + token,
                "removable.teacher." + token + "@example.test", "+20 122 000 0000", "Network",
                "removable_teacher_" + token, "Removable-password-" + token);
        Course course = new Course(0, "TF-" + token.substring(0, 12), "Teachers Frame Course " + token,
                "Frame integration test course", 3);
        boolean courseCreated = false;
        boolean assignmentCreated = false;
        long createdTeacherId = 0;
        AuthenticatedUser adminUser = null;
        AuthenticatedUser teacherUser = null;
        AdminAuthenticator authenticator = null;

        try {
            require(TeachersFrame.allowedDepartments().equals(java.util.List.of("Software", "Network")),
                    "teacher department choices should use project department values");

            provider.add(new TeachersFrame.TeacherInput(teacher.getName(), teacher.getEmail(), teacher.getPhone(),
                    teacher.getDepartment(), teacher.getUsername(), teacherPassword));
            require(teacher.getTeacherId() == 0, "the input model should remain separate from the inserted model");
            Teacher persistedTeacher = teacherDAO.searchTeachers(token).stream()
                    .filter(row -> row.getUsername().equals(teacher.getUsername())).findFirst().orElse(null);
            require(persistedTeacher != null && persistedTeacher.getTeacherId() > 0,
                    "new teacher should be persisted to SQLite");
            createdTeacherId = persistedTeacher.getTeacherId();
            require(!teacherPassword.equals(persistedTeacher.getPassword()), "new teacher password should be hashed");

            TeachersFrame.SQLiteTeacherProvider afterRestart =
                    new TeachersFrame.SQLiteTeacherProvider(operationAuthenticator, operationUser,
                            new TeacherDAO(), new CourseDAO());
            require(afterRestart.getAll().stream().anyMatch(row -> row.teacherId() == persistedTeacher.getTeacherId()),
                    "teacher should remain available through fresh DAO instances");

            String originalHash = persistedTeacher.getPassword();
            afterRestart.update(persistedTeacher.getTeacherId(), new TeachersFrame.TeacherInput(
                    "Updated " + teacher.getName(), teacher.getEmail(), teacher.getPhone(), "Network",
                    teacher.getUsername(), ""));
            Teacher updated = teacherDAO.getTeacherById(persistedTeacher.getTeacherId());
            require(updated.getName().startsWith("Updated "), "teacher profile changes should persist");
            require(updated.getDepartment().equals("Network"), "teacher department should update");
            require(updated.getPassword().equals(originalHash), "blank edit password should preserve its hash");

            afterRestart.update(updated.getTeacherId(), new TeachersFrame.TeacherInput(
                    updated.getName(), updated.getEmail(), updated.getPhone(), updated.getDepartment(),
                    updated.getUsername(), replacementPassword));
            Teacher passwordChanged = teacherDAO.getTeacherById(updated.getTeacherId());
            require(!passwordChanged.getPassword().equals(replacementPassword), "replacement password must be hashed");
            require(!passwordChanged.getPassword().equals(originalHash), "replacement password should replace old hash");
            require(teacherDAO.authenticateTeacher(updated.getUsername(), replacementPassword) != null,
                    "replacement password should authenticate");

            require(afterRestart.search(token).stream().anyMatch(row -> row.teacherId() == updated.getTeacherId()),
                    "teacher search should query SQLite");

            teacherDAO.addTeacher(removableTeacher);
            courseDAO.addCourse(course);
            courseCreated = true;
            courseDAO.assignTeacherToCourse(course.getCourseId(), updated.getTeacherId());
            assignmentCreated = true;
            TeachersFrame.TeacherRow assignedRow = afterRestart.getAll().stream()
                    .filter(row -> row.teacherId() == updated.getTeacherId()).findFirst().orElseThrow();
            require(assignedRow.assignedCourses().contains(course.getCourseCode() + " — " + course.getCourseName()),
                    "assigned course label should be present in the teacher directory data");
            expectForeignKey(() -> afterRestart.delete(updated.getTeacherId()));
            require(teacherDAO.getTeacherById(updated.getTeacherId()) != null,
                    "teacher linked to a course should not be deleted");

            afterRestart.delete(removableTeacher.getTeacherId());
            require(teacherDAO.getTeacherById(removableTeacher.getTeacherId()) == null,
                    "unreferenced teacher should be deleted");

            authenticator = new AdminAuthenticator(Map.of(
                    AdminAuthenticator.ADMIN_USERNAME_ENV, adminUsername,
                    AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV, PasswordHasher.hash(adminPassword)), teacherDAO);
            adminUser = authenticator.authenticate(adminUsername, adminPassword);
            teacherUser = authenticator.authenticate(updated.getUsername(), replacementPassword);
            require(TeachersFrame.isAuthorizedForTeacherManagement(authenticator, adminUser),
                    "authenticated Admin should pass the frame guard");
            require(!TeachersFrame.isAuthorizedForTeacherManagement(authenticator, teacherUser),
                    "authenticated Teacher should be rejected");
            require(!TeachersFrame.isAuthorizedForTeacherManagement(authenticator,
                    new AuthenticatedUser(AdminAuthenticator.Role.ADMIN, adminUsername, null)),
                    "a forged Admin role should be rejected");
            operationAuthenticator.clearSession(operationUser);
            expectExpired(() -> provider.getAll());
            System.out.println("TeachersFrame integration checks passed.");
        } finally {
            operationAuthenticator.clearSession(operationUser);
            if (authenticator != null) {
                authenticator.clearSession(adminUser);
                authenticator.clearSession(teacherUser);
            }
            if (assignmentCreated) {
                courseDAO.removeTeacherFromCourse(course.getCourseId(), createdTeacherId);
            }
            if (courseCreated) {
                courseDAO.deleteCourse(course.getCourseId());
            }
            for (Teacher leftover : teacherDAO.searchTeachers(token)) {
                teacherDAO.deleteTeacher(leftover.getTeacherId());
            }
        }
    }

    @FunctionalInterface
    private interface SqlAction { void run() throws Exception; }

    private static void expectForeignKey(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("deleting a teacher with a course relationship should fail");
        } catch (SQLException expected) {
            require(expected.getMessage().toLowerCase(java.util.Locale.ROOT).contains("foreign key"),
                    "expected foreign-key failure, got: " + expected.getMessage());
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void expectExpired(SqlAction action) throws Exception {
        try { action.run(); throw new AssertionError("invalidated teacher provider should be rejected"); }
        catch (ProtectedSession.ExpiredSessionException expected) { }
    }
}
