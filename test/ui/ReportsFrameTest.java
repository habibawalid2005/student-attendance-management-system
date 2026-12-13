package ui;

import database.AdminAuthenticator;
import database.AttendanceDAO;
import database.CourseDAO;
import database.PasswordHasher;
import database.ReportDAO;
import database.ReportDAO.ReportData;
import database.SessionDAO;
import database.StudentCourseDAO;
import database.StudentDAO;
import database.TeacherDAO;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import models.Attendance;
import models.Course;
import models.Session;
import models.Student;
import models.Teacher;

/** Headless integration checks for ReportsFrame's SQLite provider and report rules. */
public final class ReportsFrameTest {
    private ReportsFrameTest() { }

    public static void main(String[] args) throws Exception {
        String token = UUID.randomUUID().toString().replace("-", "");
        StudentDAO studentDAO = new StudentDAO();
        TeacherDAO teacherDAO = new TeacherDAO();
        CourseDAO courseDAO = new CourseDAO();
        StudentCourseDAO enrollmentDAO = new StudentCourseDAO();
        SessionDAO sessionDAO = new SessionDAO();
        AttendanceDAO attendanceDAO = new AttendanceDAO();
        String operationAdmin = "reports_operation_admin_" + UUID.randomUUID().toString().replace("-", "");
        String operationPassword = "Operation-password-" + operationAdmin;
        AdminAuthenticator operationAuthenticator = new AdminAuthenticator(Map.of(
                AdminAuthenticator.ADMIN_USERNAME_ENV, operationAdmin,
                AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV, PasswordHasher.hash(operationPassword)), teacherDAO);
        AdminAuthenticator.AuthenticatedUser operationUser = operationAuthenticator.authenticate(operationAdmin, operationPassword);
        ReportsFrame.SQLiteReportProvider provider = new ReportsFrame.SQLiteReportProvider(
                operationAuthenticator, operationUser, courseDAO, new ReportDAO());
        List<Student> students = new ArrayList<>();
        List<Session> sessions = new ArrayList<>();
        Teacher teacher = new Teacher(0, "Report Teacher " + token, "report." + token + "@example.test",
                "+20 111 222 3333", "Software", "report_teacher_" + token, "Teacher-password-" + token);
        Course course = new Course(0, "RP-" + token.substring(0, 10), "Report Course " + token, "test", 3);
        Course emptyCourse = new Course(0, "RE-" + token.substring(0, 10), "Empty Report " + token, "test", 3);
        AdminAuthenticator authenticator = null;
        AdminAuthenticator.AuthenticatedUser admin = null;
        AdminAuthenticator.AuthenticatedUser teacherUser = null;
        try {
            teacherDAO.addTeacher(teacher);
            courseDAO.addCourse(course);
            courseDAO.addCourse(emptyCourse);
            courseDAO.assignTeacherToCourse(course.getCourseId(), teacher.getTeacherId());
            courseDAO.assignTeacherToCourse(emptyCourse.getCourseId(), teacher.getTeacherId());

            for (int i = 1; i <= 4; i++) {
                Student student = new Student(0, "Report Student " + i + " " + token, "report." + i + "." + token + "@example.test", "+20 100 200 300" + i, "Software", 2026);
                studentDAO.addStudent(student);
                students.add(student);
                enrollmentDAO.enrollStudent(student.getStudentId(), course.getCourseId());
            }
            String[] dates = { "2027-02-01", "2027-02-02", "2027-02-03", "2027-02-04", "2027-01-31", "2027-02-05" };
            for (int i = 0; i < dates.length; i++) {
                Session session = new Session(0, course.getCourseId(), teacher.getTeacherId(), dates[i], "09:00", "10:00", "OPEN");
                sessionDAO.createSession(session);
                sessions.add(session);
            }
            // Four CLOSED sessions in range. The fifth CLOSED session is outside; the sixth is OPEN.
            mark(attendanceDAO, students.get(0), sessions.get(0), "PRESENT");
            mark(attendanceDAO, students.get(0), sessions.get(1), "ABSENT");
            mark(attendanceDAO, students.get(0), sessions.get(2), "ABSENT");
            mark(attendanceDAO, students.get(0), sessions.get(3), "PRESENT");
            mark(attendanceDAO, students.get(1), sessions.get(0), "ABSENT");
            mark(attendanceDAO, students.get(1), sessions.get(1), "PRESENT");
            mark(attendanceDAO, students.get(1), sessions.get(2), "PRESENT");
            mark(attendanceDAO, students.get(1), sessions.get(3), "PRESENT");
            mark(attendanceDAO, students.get(3), sessions.get(0), "ABSENT");
            mark(attendanceDAO, students.get(3), sessions.get(1), "PRESENT");
            mark(attendanceDAO, students.get(0), sessions.get(4), "ABSENT");
            mark(attendanceDAO, students.get(0), sessions.get(5), "ABSENT");
            for (int i = 0; i < 5; i++) sessionDAO.updateSessionStatus(sessions.get(i).getSessionId(), "CLOSED");

            ReportData report = provider.generate(course.getCourseId(), LocalDate.parse("2027-02-01"),
                    LocalDate.parse("2027-02-04"));
            require(report.closedSessionCount() == 4, "only four CLOSED sessions in the selected range count");
            require(report.students().size() == 4, "all enrolled students must appear, including no-record students");
            ReportDAO.StudentReport row1 = find(report, students.get(0).getStudentId());
            require(row1.totalSessions() == 4 && row1.presentCount() == 2 && row1.absentCount() == 2,
                    "present, absent and denominator counts should match CLOSED in-range sessions");
            require(row1.missingRecords() == 0 && row1.absencePercentage() == 50.0,
                    "absence percentage should equal absent / closed sessions * 100");
            ReportDAO.StudentReport row2 = find(report, students.get(1).getStudentId());
            require(row2.absencePercentage() == 25.0 && row2.missingRecords() == 0,
                    "exactly 25 percent should remain at the threshold");
            require(!ReportsFrame.isAboveAbsenceThreshold(25.0) && ReportsFrame.isAboveAbsenceThreshold(25.01),
                    "only values greater than 25 percent are highlighted");
            require(ReportsFrame.absencePercentageColor(25.0).equals(UiTheme.TEXT)
                    && ReportsFrame.absencePercentageColor(25.01).equals(UiTheme.DANGER),
                    "threshold styling should use red only above 25 percent");
            require(contrast(ReportsFrame.absencePercentageColor(25.0), UiTheme.WHITE) >= 4.5
                    && contrast(ReportsFrame.absencePercentageColor(25.01), UiTheme.WHITE) >= 4.5,
                    "report percentage text should remain readable on white table rows");
            ReportDAO.StudentReport noRecords = find(report, students.get(2).getStudentId());
            require(noRecords.totalSessions() == 4 && noRecords.presentCount() == 0 && noRecords.absentCount() == 0
                    && noRecords.missingRecords() == 4 && noRecords.absencePercentage() == 0.0,
                    "students with no records should appear with every session transparently missing");
            ReportDAO.StudentReport partial = find(report, students.get(3).getStudentId());
            require(partial.absentCount() == 1 && partial.presentCount() == 1 && partial.missingRecords() == 2,
                    "unrecorded sessions must be reported separately, not treated as present or absent");

            ReportData rangeReport = provider.generate(course.getCourseId(), LocalDate.parse("2027-02-01"),
                    LocalDate.parse("2027-02-02"));
            require(rangeReport.closedSessionCount() == 2 && find(rangeReport, students.get(0).getStudentId()).absentCount() == 1,
                    "inclusive date filtering should use only selected dates");
            ReportData noSessions = provider.generate(course.getCourseId(), LocalDate.parse("2027-03-01"),
                    LocalDate.parse("2027-03-31"));
            require(noSessions.closedSessionCount() == 0 && noSessions.students().size() == 4,
                    "enrolled students remain visible when a date range has no CLOSED sessions");
            ReportData noStudents = provider.generate(emptyCourse.getCourseId(), LocalDate.parse("2027-02-01"),
                    LocalDate.parse("2027-02-04"));
            require(noStudents.closedSessionCount() == 0 && noStudents.students().isEmpty(),
                    "empty course should report no sessions and no students");

            String username = "report_admin_" + token;
            String password = "Admin-password-" + token;
            authenticator = new AdminAuthenticator(Map.of(AdminAuthenticator.ADMIN_USERNAME_ENV, username,
                    AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV, PasswordHasher.hash(password)), teacherDAO);
            admin = authenticator.authenticate(username, password);
            teacherUser = authenticator.authenticate(teacher.getUsername(), "Teacher-password-" + token);
            require(ReportsFrame.isAuthorizedForReports(authenticator, admin), "authenticated Admin may access reports");
            require(!ReportsFrame.isAuthorizedForReports(authenticator, teacherUser), "Teacher must not access reports");
            require(!ReportsFrame.isAuthorizedForReports(authenticator,
                    new AdminAuthenticator.AuthenticatedUser(AdminAuthenticator.Role.ADMIN, username, null)),
                    "forged Admin identity must be rejected");
            operationAuthenticator.clearSession(operationUser);
            try {
                provider.getCourses();
                throw new AssertionError("invalidated report provider should be rejected");
            } catch (ProtectedSession.ExpiredSessionException expected) { }
            System.out.println("ReportsFrame integration checks passed.");
        } finally {
            operationAuthenticator.clearSession(operationUser);
            if (authenticator != null) { authenticator.clearSession(admin); authenticator.clearSession(teacherUser); }
            for (Session session : sessions) {
                for (Student student : students) {
                    if (attendanceDAO.getAttendanceByStudentAndSession(student.getStudentId(), session.getSessionId()) != null)
                        attendanceDAO.deleteAttendance(attendanceDAO.getAttendanceByStudentAndSession(
                                student.getStudentId(), session.getSessionId()).getAttendanceId());
                }
                sessionDAO.deleteSession(session.getSessionId());
            }
            for (Student student : students) enrollmentDAO.removeStudentFromCourse(student.getStudentId(), course.getCourseId());
            courseDAO.removeTeacherFromCourse(course.getCourseId(), teacher.getTeacherId());
            courseDAO.removeTeacherFromCourse(emptyCourse.getCourseId(), teacher.getTeacherId());
            courseDAO.deleteCourse(course.getCourseId());
            courseDAO.deleteCourse(emptyCourse.getCourseId());
            for (Student student : students) studentDAO.deleteStudent(student.getStudentId());
            teacherDAO.deleteTeacher(teacher.getTeacherId());
        }
    }

    private static void mark(AttendanceDAO dao, Student student, Session session, String status) throws Exception {
        dao.markAttendance(new Attendance(0, student.getStudentId(), session.getSessionId(), status, null));
    }
    private static ReportDAO.StudentReport find(ReportData report, long studentId) {
        return report.students().stream().filter(row -> row.studentId() == studentId).findFirst()
                .orElseThrow(() -> new AssertionError("missing student row " + studentId));
    }
    private static double contrast(java.awt.Color foreground, java.awt.Color background) {
        double first = luminance(foreground), second = luminance(background);
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }
    private static double luminance(java.awt.Color color) {
        double r = linear(color.getRed()), g = linear(color.getGreen()), b = linear(color.getBlue());
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }
    private static double linear(int component) {
        double value = component / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
