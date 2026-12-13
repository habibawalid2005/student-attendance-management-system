package database;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import models.Course;
import models.Session;
import models.Student;
import models.Teacher;

/** Verifies that manual attendance batches commit or roll back as one unit. */
public final class AttendanceBatchTransactionTest {
    private AttendanceBatchTransactionTest() { }

    public static void main(String[] args) throws Exception {
        String token = UUID.randomUUID().toString().replace("-", "");
        TeacherDAO teacherDAO = new TeacherDAO();
        CourseDAO courseDAO = new CourseDAO();
        StudentDAO studentDAO = new StudentDAO();
        StudentCourseDAO enrollmentDAO = new StudentCourseDAO();
        SessionDAO sessionDAO = new SessionDAO();
        AttendanceDAO attendanceDAO = new AttendanceDAO();
        Teacher teacher = new Teacher(0, "Batch Teacher " + token, "batch." + token + "@example.test",
                "+20 111 000 0000", "Software", "batch_teacher_" + token, "Batch-password-" + token);
        Course course = new Course(0, "BAT-" + token.substring(0, 10), "Batch Course " + token, "test", 3);
        List<Student> students = List.of(
                makeStudent(token, 1), makeStudent(token, 2));
        Session committedSession = null;
        Session failedSession = null;
        boolean assigned = false;
        boolean courseCreated = false;
        try {
            teacherDAO.addTeacher(teacher);
            courseDAO.addCourse(course);
            courseCreated = true;
            courseDAO.assignTeacherToCourse(course.getCourseId(), teacher.getTeacherId());
            assigned = true;
            for (Student student : students) {
                studentDAO.addStudent(student);
                enrollmentDAO.enrollStudent(student.getStudentId(), course.getCourseId());
            }
            committedSession = createSession(sessionDAO, course, teacher, "2027-04-01");
            failedSession = createSession(sessionDAO, course, teacher, "2027-04-02");
            Map<Long, String> statuses = new LinkedHashMap<>();
            statuses.put(students.get(0).getStudentId(), "PRESENT");
            statuses.put(students.get(1).getStudentId(), "ABSENT");

            AttendanceDAO.ManualBatchResult result = attendanceDAO.saveManualAttendanceBatch(
                    committedSession.getSessionId(), statuses);
            require(result.inserted() == 2 && result.updated() == 0 && result.unchanged() == 0,
                    "a successful batch should commit both new attendance records");
            require(attendanceDAO.getAttendanceBySession(committedSession.getSessionId()).size() == 2,
                    "both successful attendance rows should persist");
            require("PRESENT".equals(attendanceDAO.getAttendanceByStudentAndSession(
                    students.get(0).getStudentId(), committedSession.getSessionId()).getStatus())
                    && "ABSENT".equals(attendanceDAO.getAttendanceByStudentAndSession(
                            students.get(1).getStudentId(), committedSession.getSessionId()).getStatus()),
                    "the successful batch should persist each requested status");
            AttendanceDAO.ManualBatchResult repeated = attendanceDAO.saveManualAttendanceBatch(
                    committedSession.getSessionId(), statuses);
            require(repeated.inserted() == 0 && repeated.unchanged() == 2,
                    "repeating the same batch should preserve duplicate protection and remain idempotent");

            AttendanceDAO failingDAO = new AttendanceDAO() {
                @Override void afterManualBatchMutation(int completedRecords) throws SQLException {
                    if (completedRecords == 2) throw new SQLException("Injected failure after second row.");
                }
            };
            attendanceDAO.markAttendance(new models.Attendance(0, students.get(0).getStudentId(),
                    failedSession.getSessionId(), "PRESENT", null));
            Map<Long, String> failingStatuses = new LinkedHashMap<>(statuses);
            failingStatuses.put(students.get(0).getStudentId(), "ABSENT");
            try {
                failingDAO.saveManualAttendanceBatch(failedSession.getSessionId(), failingStatuses);
                throw new AssertionError("injected batch failure should be propagated");
            } catch (SQLException expected) {
                require(expected.getMessage().contains("Injected failure"), "the injected error should remain visible");
            }
            List<models.Attendance> rolledBackRows = attendanceDAO.getAttendanceBySession(failedSession.getSessionId());
            require(rolledBackRows.size() == 1 && "PRESENT".equals(rolledBackRows.getFirst().getStatus())
                    && attendanceDAO.getAttendanceByStudentAndSession(students.get(1).getStudentId(),
                            failedSession.getSessionId()) == null,
                    "a failed batch must roll back its status update and inserted record");
            System.out.println("AttendanceBatchTransaction integration checks passed.");
        } finally {
            for (Session session : new Session[] { committedSession, failedSession }) {
                if (session == null) continue;
                for (var attendance : attendanceDAO.getAttendanceBySession(session.getSessionId())) {
                    attendanceDAO.deleteAttendance(attendance.getAttendanceId());
                }
                sessionDAO.deleteSession(session.getSessionId());
            }
            for (Student student : students) {
                if (student.getStudentId() > 0) {
                    if (enrollmentDAO.isStudentEnrolled(student.getStudentId(), course.getCourseId())) {
                        enrollmentDAO.removeStudentFromCourse(student.getStudentId(), course.getCourseId());
                    }
                    studentDAO.deleteStudent(student.getStudentId());
                }
            }
            if (assigned) courseDAO.removeTeacherFromCourse(course.getCourseId(), teacher.getTeacherId());
            if (courseCreated) courseDAO.deleteCourse(course.getCourseId());
            if (teacher.getTeacherId() > 0) teacherDAO.deleteTeacher(teacher.getTeacherId());
        }
    }

    private static Student makeStudent(String token, int n) {
        return new Student(0, "Batch Student " + n + " " + token, "batch." + n + "." + token + "@example.test", "+20 100 000 000" + n, "Software", 2026);
    }

    private static Session createSession(SessionDAO dao, Course course, Teacher teacher, String date) throws SQLException {
        Session session = new Session(0, course.getCourseId(), teacher.getTeacherId(), date, "09:00", "10:00", "OPEN");
        dao.createSession(session);
        return session;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
