package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import database.CourseDAO;
import database.DashboardStatsDAO;
import database.DashboardStatsDAO.Statistics;
import database.PasswordHasher;
import database.SessionDAO;
import database.StudentDAO;
import database.TeacherDAO;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import models.Course;
import models.Session;
import models.Student;
import models.Teacher;

/** Integration checks for role navigation, database statistics, and logout session clearing. */
public final class DashboardFrameTest {
    private DashboardFrameTest() {
    }

    public static void main(String[] args) throws Exception {
        StudentDAO studentDAO = new StudentDAO();
        TeacherDAO teacherDAO = new TeacherDAO();
        CourseDAO courseDAO = new CourseDAO();
        SessionDAO sessionDAO = new SessionDAO();
        DashboardStatsDAO statsDAO = new DashboardStatsDAO();
        String token = UUID.randomUUID().toString().replace("-", "");
        String teacherUsername = "dashboard_teacher_" + token;
        String teacherPassword = "Dashboard-teacher-" + token;
        String adminUsername = "dashboard_admin_" + token;
        String adminPassword = "Dashboard-admin-" + token;
        Student student = new Student(0, "Dashboard Test Student " + token, "dashboard.student." + token + "@example.test", "+20 100 000 0000", "Testing", 2026);
        Teacher teacher = new Teacher(0, "Dashboard Test Teacher " + token,
                "dashboard.teacher." + token + "@example.test", "+20 111 000 0000",
                "Testing", teacherUsername, teacherPassword);
        Course course = new Course(0, "DASH-" + token, "Dashboard Test Course " + token, "Dashboard test", 3);
        Session session = new Session(0, 0, 0, "2026-12-10", "09:00", "10:00", "OPEN");
        AuthenticatedUser adminUser = null;
        AuthenticatedUser teacherUser = null;
        AdminAuthenticator authenticator = null;

        try {
            Statistics before = DashboardFrame.readDashboardStatistics(statsDAO);
            studentDAO.addStudent(student);
            Statistics withStudent = DashboardFrame.readDashboardStatistics(statsDAO);
            require(withStudent.totalStudents() == before.totalStudents() + 1,
                    "dashboard refresh should show a newly added student");
            teacherDAO.addTeacher(teacher);
            Statistics withTeacher = DashboardFrame.readDashboardStatistics(statsDAO);
            require(withTeacher.totalStudents() == withStudent.totalStudents(),
                    "adding a teacher should not change the student dashboard count");
            require(withTeacher.totalTeachers() == before.totalTeachers() + 1,
                    "dashboard refresh should show a newly added teacher");
            courseDAO.addCourse(course);
            courseDAO.assignTeacherToCourse(course.getCourseId(), teacher.getTeacherId());
            session.setCourseId(course.getCourseId());
            session.setTeacherId(teacher.getTeacherId());
            sessionDAO.createSession(session);

            Statistics after = DashboardFrame.readDashboardStatistics(statsDAO);
            require(after.totalStudents() == before.totalStudents() + 1, "student statistic should come from SQLite");
            require(after.totalTeachers() == before.totalTeachers() + 1, "teacher statistic should come from SQLite");
            require(after.totalCourses() == before.totalCourses() + 1, "course statistic should come from SQLite");
            require(after.totalSessions() == before.totalSessions() + 1, "session statistic should come from SQLite");

            String adminHash = PasswordHasher.hash(adminPassword);
            authenticator = new AdminAuthenticator(
                    Map.of(
                            AdminAuthenticator.ADMIN_USERNAME_ENV, adminUsername,
                            AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV, adminHash),
                    teacherDAO);
            adminUser = authenticator.authenticate(adminUsername, adminPassword);
            teacherUser = authenticator.authenticate(teacherUsername, teacherPassword);
            require(adminUser != null && teacherUser != null, "test accounts should authenticate");

            require(DashboardFrame.navigationItemsForRole(adminUser.role()).equals(List.of(
                    "Dashboard", "Students", "Teachers", "Courses", "Enrollments", "Sessions", "Attendance", "Reports", "Bulk Import")),
                    "Admin should see every requested navigation entry");
            require(DashboardFrame.navigationItemsForRole(teacherUser.role()).equals(List.of(
                    "Dashboard", "My Courses", "Sessions", "Attendance")),
                    "Teacher should see only teacher navigation entries");
            require(DashboardFrame.opensStudentsManagement(adminUser.role(), "Students"),
                    "clicking the Admin Students navigation entry should open student management");
            require(!DashboardFrame.opensStudentsManagement(teacherUser.role(), "Students")
                    && !DashboardFrame.opensStudentsManagement(adminUser.role(), "Student"),
                    "student management navigation must remain Admin-only and match its sidebar label");
            require(DashboardFrame.opensBulkImport(adminUser.role(), "Bulk Import")
                    && !DashboardFrame.opensBulkImport(teacherUser.role(), "Bulk Import"),
                    "Bulk Import navigation must open for Admin and remain hidden from Teachers");
            require(!DashboardFrame.navigationItemsForRole(teacherUser.role()).contains("Students")
                    && !DashboardFrame.navigationItemsForRole(teacherUser.role()).contains("Reports"),
                    "Teacher navigation must hide Admin-only modules");

            AuthenticatedUser forgedUser = new AuthenticatedUser(Role.ADMIN, "forged", null);
            require(!DashboardFrame.isValidSession(authenticator, forgedUser),
                    "a role value constructed outside authentication must not grant dashboard access");
            require(DashboardFrame.isValidSession(authenticator, adminUser),
                    "authenticator-issued session should be accepted");

            AtomicBoolean returnedToLogin = new AtomicBoolean(false);
            AtomicInteger closedWindows = new AtomicInteger();
            DashboardFrame.ModuleWindowRegistry windowRegistry = new DashboardFrame.ModuleWindowRegistry();
            windowRegistry.register("students", closedWindows::incrementAndGet);
            windowRegistry.register("reports", closedWindows::incrementAndGet);
            DashboardFrame.clearSessionDisposeWindowsAndReturnToLogin(authenticator, adminUser, windowRegistry,
                    () -> returnedToLogin.set(true));
            require(returnedToLogin.get(), "logout should invoke the return-to-login action");
            require(closedWindows.get() == 2 && windowRegistry.size() == 0,
                    "logout should dispose and unregister every open module window");
            require(!authenticator.isAuthenticated(adminUser), "logout should invalidate the current session");
            System.out.println("DashboardFrame integration checks passed.");
        } finally {
            if (authenticator != null) {
                authenticator.clearSession(adminUser);
                authenticator.clearSession(teacherUser);
            }
            cleanup(studentDAO, teacherDAO, courseDAO, sessionDAO, token);
        }
    }

    private static void cleanup(StudentDAO studentDAO, TeacherDAO teacherDAO, CourseDAO courseDAO,
            SessionDAO sessionDAO, String token) throws SQLException {
        for (Course course : courseDAO.searchCourses(token)) {
            for (Session session : sessionDAO.getSessionsByCourse(course.getCourseId())) {
                sessionDAO.deleteSession(session.getSessionId());
            }
            for (Teacher assignedTeacher : courseDAO.getTeachersForCourse(course.getCourseId())) {
                courseDAO.removeTeacherFromCourse(course.getCourseId(), assignedTeacher.getTeacherId());
            }
            courseDAO.deleteCourse(course.getCourseId());
        }
        for (Student student : studentDAO.searchStudents(token)) {
            studentDAO.deleteStudent(student.getStudentId());
        }
        for (Teacher teacher : teacherDAO.searchTeachers(token)) {
            teacherDAO.deleteTeacher(teacher.getTeacherId());
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
