package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.CourseDAO;
import database.PasswordHasher;
import database.TeacherDAO;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import models.Course;
import models.Teacher;

/** Headless integration coverage for CoursesFrame persistence and assignments. */
public final class CoursesFrameTest {
    private CoursesFrameTest() {
    }

    public static void main(String[] args) throws Exception {
        CourseDAO courseDAO = new CourseDAO();
        TeacherDAO teacherDAO = new TeacherDAO();
        String token = UUID.randomUUID().toString().replace("-", "");
        String operationAdmin = "courses_operation_admin_" + token;
        String operationPassword = "Operation-password-" + token;
        AdminAuthenticator operationAuthenticator = new AdminAuthenticator(Map.of(
                AdminAuthenticator.ADMIN_USERNAME_ENV, operationAdmin,
                AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV, PasswordHasher.hash(operationPassword)), teacherDAO);
        AuthenticatedUser operationUser = operationAuthenticator.authenticate(operationAdmin, operationPassword);
        CoursesFrame.SQLiteCourseProvider provider = new CoursesFrame.SQLiteCourseProvider(
                operationAuthenticator, operationUser, courseDAO, teacherDAO);
        Teacher firstTeacher = new Teacher(0, "Courses Frame Teacher One " + token,
                "courses.frame.one." + token + "@example.test", "+20 111 000 0000", "Software",
                "courses_frame_one_" + token, "First-password-" + token);
        Teacher secondTeacher = new Teacher(0, "Courses Frame Teacher Two " + token,
                "courses.frame.two." + token + "@example.test", "+20 122 000 0000", "Network",
                "courses_frame_two_" + token, "Second-password-" + token);
        boolean courseCreated = false;
        AuthenticatedUser adminUser = null;
        AuthenticatedUser teacherUser = null;
        AdminAuthenticator authenticator = null;
        long courseId = 0;

        try {
            teacherDAO.addTeacher(firstTeacher);
            teacherDAO.addTeacher(secondTeacher);
            CoursesFrame.CourseInput input = new CoursesFrame.CourseInput(
                    "CF-" + token.substring(0, 12), "Courses Frame Test " + token, "Initial description", 4);
            provider.add(input);
            Course persisted = courseDAO.searchCourses(token).stream().findFirst().orElse(null);
            require(persisted != null && persisted.getCourseId() > 0, "course should persist in SQLite");
            courseId = persisted.getCourseId();
            long persistedCourseId = courseId;
            courseCreated = true;

            CoursesFrame.SQLiteCourseProvider afterRestart =
                    new CoursesFrame.SQLiteCourseProvider(operationAuthenticator, operationUser,
                            new CourseDAO(), new TeacherDAO());
            require(afterRestart.getAllCourses().stream().anyMatch(row -> row.courseId() == persistedCourseId),
                    "course should remain available through fresh DAO instances");

            afterRestart.update(courseId, new CoursesFrame.CourseInput(input.courseCode(),
                    "Updated " + input.courseName(), "Updated description", 3));
            Course updated = courseDAO.getCourseById(courseId);
            require(updated.getCourseName().startsWith("Updated "), "course name edit should persist");
            require(updated.getDescription().equals("Updated description"), "description edit should persist");
            require(updated.getCreditHours() == 3, "credit-hour edit should persist");
            require(afterRestart.searchCourses(token).stream().anyMatch(row -> row.courseId() == persistedCourseId),
                    "course search should query SQLite");

            afterRestart.assignTeacher(courseId, firstTeacher.getTeacherId());
            afterRestart.assignTeacher(courseId, secondTeacher.getTeacherId());
            List<CoursesFrame.TeacherOption> assigned = afterRestart.getTeachersForCourse(courseId);
            require(assigned.size() == 2, "a course should accept multiple assigned teachers");
            require(assigned.stream().anyMatch(option -> option.name().equals(firstTeacher.getName()))
                    && assigned.stream().anyMatch(option -> option.name().equals(secondTeacher.getName())),
                    "assigned teacher names should be available to the course table");

            expectDuplicateAssignment(() -> afterRestart.assignTeacher(persistedCourseId, firstTeacher.getTeacherId()));
            require(afterRestart.getTeachersForCourse(courseId).size() == 2,
                    "duplicate assignment should not create another relationship");

            expectForeignKey(() -> afterRestart.delete(persistedCourseId));
            require(courseDAO.getCourseById(courseId) != null,
                    "a course with teacher assignments should not be deleted");

            afterRestart.removeTeacher(courseId, secondTeacher.getTeacherId());
            require(afterRestart.getTeachersForCourse(courseId).size() == 1,
                    "removing an assignment should leave the other teacher assigned");
            afterRestart.removeTeacher(courseId, firstTeacher.getTeacherId());
            require(afterRestart.getTeachersForCourse(courseId).isEmpty(),
                    "all assignments should be removable");
            afterRestart.delete(courseId);
            courseCreated = false;
            require(courseDAO.getCourseById(courseId) == null, "unreferenced course should be deleted");

            String adminUsername = "courses_frame_admin_" + token;
            String adminPassword = "Admin-password-" + token;
            authenticator = new AdminAuthenticator(Map.of(
                    AdminAuthenticator.ADMIN_USERNAME_ENV, adminUsername,
                    AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV, PasswordHasher.hash(adminPassword)), teacherDAO);
            adminUser = authenticator.authenticate(adminUsername, adminPassword);
            teacherUser = authenticator.authenticate(firstTeacher.getUsername(), "First-password-" + token);
            require(CoursesFrame.isAuthorizedForCourseManagement(authenticator, adminUser),
                    "an authenticated Admin should pass the frame guard");
            require(!CoursesFrame.isAuthorizedForCourseManagement(authenticator, teacherUser),
                    "a Teacher session should be rejected");
            require(!CoursesFrame.isAuthorizedForCourseManagement(authenticator,
                    new AuthenticatedUser(AdminAuthenticator.Role.ADMIN, adminUsername, null)),
                    "a fabricated Admin role should be rejected");
            operationAuthenticator.clearSession(operationUser);
            expectExpired(() -> provider.getAllCourses());
            System.out.println("CoursesFrame integration checks passed.");
        } finally {
            operationAuthenticator.clearSession(operationUser);
            if (authenticator != null) {
                authenticator.clearSession(adminUser);
                authenticator.clearSession(teacherUser);
            }
            if (courseCreated) {
                for (Teacher assigned : courseDAO.getTeachersForCourse(courseId)) {
                    courseDAO.removeTeacherFromCourse(courseId, assigned.getTeacherId());
                }
                courseDAO.deleteCourse(courseId);
            }
            for (Teacher leftover : teacherDAO.searchTeachers(token)) {
                teacherDAO.deleteTeacher(leftover.getTeacherId());
            }
        }
    }

    @FunctionalInterface
    private interface SqlAction { void run() throws Exception; }

    private static void expectDuplicateAssignment(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("duplicate course-teacher assignment should be rejected");
        } catch (SQLException expected) {
            require(expected.getMessage().toLowerCase(java.util.Locale.ROOT).contains("already assigned"),
                    "duplicate assignment should have a clear error message");
        }
    }

    private static void expectExpired(SqlAction action) throws Exception {
        try { action.run(); throw new AssertionError("invalidated course provider should be rejected"); }
        catch (ProtectedSession.ExpiredSessionException expected) { }
    }

    private static void expectForeignKey(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("course with teacher relationships should not be deleted");
        } catch (SQLException expected) {
            require(expected.getMessage().toLowerCase(java.util.Locale.ROOT).contains("referenced"),
                    "course deletion should report the relationship restriction");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
