package database;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import models.Attendance;
import models.Course;
import models.Session;
import models.Student;
import models.Teacher;

/** Standalone integration check for attendance records. */
public final class AttendanceDAOTest {
    private AttendanceDAOTest() {
    }

    public static void main(String[] args) throws Exception {
        StudentDAO studentDAO = new StudentDAO();
        TeacherDAO teacherDAO = new TeacherDAO();
        CourseDAO courseDAO = new CourseDAO();
        StudentCourseDAO studentCourseDAO = new StudentCourseDAO();
        SessionDAO sessionDAO = new SessionDAO();
        AttendanceDAO attendanceDAO = new AttendanceDAO();
        String token = UUID.randomUUID().toString().replace("-", "");
        Student presentStudent = createStudent(token, "present");
        Student absentStudent = createStudent(token, "absent");
        Student unenrolledStudent = createStudent(token, "unenrolled");
        Teacher teacher = createTeacher(token);
        Course course = new Course(0, "ATT-" + token, "Attendance Course " + token, "Attendance DAO test", 3);
        Session session = new Session(0, 0, 0, "2026-12-07", "09:00", "10:00", "OPEN");
        Attendance presentRecord = new Attendance(0, 0, 0, "PRESENT", null);
        Attendance absentRecord = new Attendance(0, 0, 0, "ABSENT", null);

        try {
            studentDAO.addStudent(presentStudent);
            studentDAO.addStudent(absentStudent);
            studentDAO.addStudent(unenrolledStudent);
            teacherDAO.addTeacher(teacher);
            courseDAO.addCourse(course);
            courseDAO.assignTeacherToCourse(course.getCourseId(), teacher.getTeacherId());

            studentCourseDAO.enrollStudent(presentStudent.getStudentId(), course.getCourseId());
            studentCourseDAO.enrollStudent(absentStudent.getStudentId(), course.getCourseId());
            session.setCourseId(course.getCourseId());
            session.setTeacherId(teacher.getTeacherId());
            sessionDAO.createSession(session);

            presentRecord.setStudentId(presentStudent.getStudentId());
            presentRecord.setSessionId(session.getSessionId());
            attendanceDAO.markAttendance(presentRecord);
            absentRecord.setStudentId(absentStudent.getStudentId());
            absentRecord.setSessionId(session.getSessionId());
            attendanceDAO.markAttendance(absentRecord);

            require(presentRecord.getAttendanceId() > 0 && absentRecord.getAttendanceId() > 0,
                    "markAttendance should set generated attendance IDs");
            require(presentRecord.getRecordedAt() != null && !presentRecord.getRecordedAt().isBlank(),
                    "recorded_at should use the database timestamp default when omitted");
                        require(attendanceDAO.getAttendanceById(presentRecord.getAttendanceId()).getStatus().equals("PRESENT"),
                    "getAttendanceById should retrieve the present record");
            require(attendanceDAO.getAttendanceBySession(session.getSessionId()).size() == 2,
                    "getAttendanceBySession should return both records");
            require(attendanceDAO.getAttendanceByStudent(presentStudent.getStudentId()).size() == 1,
                    "getAttendanceByStudent should return the student's record");
            require(attendanceDAO.getAttendanceByStudentAndSession(
                    absentStudent.getStudentId(), session.getSessionId()).getStatus().equals("ABSENT"),
                    "getAttendanceByStudentAndSession should return the matching record");
            require(attendanceDAO.hasAttendanceRecord(presentStudent.getStudentId(), session.getSessionId()),
                    "hasAttendanceRecord should return true for a marked student");
            require(!attendanceDAO.hasAttendanceRecord(unenrolledStudent.getStudentId(), session.getSessionId()),
                    "hasAttendanceRecord should return false without a record");
            require(attendanceDAO.getAttendanceCountByStatus(session.getSessionId(), "PRESENT") == 1,
                    "present count should be one");
            require(attendanceDAO.getAttendanceCountByStatus(session.getSessionId(), "ABSENT") == 1,
                    "absent count should be one");

            expectDuplicate(() -> attendanceDAO.markAttendance(new Attendance(0, presentStudent.getStudentId(), session.getSessionId(), "PRESENT", null)));
            expectNotEnrolled(() -> attendanceDAO.markAttendance(new Attendance(0, unenrolledStudent.getStudentId(), session.getSessionId(), "PRESENT", null)));
            expectInvalidStatus(() -> attendanceDAO.markAttendance(new Attendance(0, presentStudent.getStudentId(), session.getSessionId(), "LATE", null)));

            String originalRecordedAt = presentRecord.getRecordedAt();
            presentRecord.setStatus("ABSENT");
            attendanceDAO.updateAttendance(presentRecord);
            Attendance updated = attendanceDAO.getAttendanceById(presentRecord.getAttendanceId());
            require(updated.getStatus().equals("ABSENT"), "updateAttendance should update status");
            require(updated.getRecordedAt().equals(originalRecordedAt), "status update should preserve recorded_at");
            require(attendanceDAO.getAttendanceCountByStatus(session.getSessionId(), "PRESENT") == 0,
                    "present count should reflect the status update");
            require(attendanceDAO.getAttendanceCountByStatus(session.getSessionId(), "ABSENT") == 2,
                    "absent count should reflect the status update");

            attendanceDAO.deleteAttendance(absentRecord.getAttendanceId());
            require(!attendanceDAO.hasAttendanceRecord(absentStudent.getStudentId(), session.getSessionId()),
                    "deleteAttendance should remove the record");
            require(attendanceDAO.getAttendanceCountByStatus(session.getSessionId(), "ABSENT") == 1,
                    "absent count should reflect deletion");
            sessionDAO.updateSessionStatus(session.getSessionId(), "CLOSED");
            try { presentRecord.setStatus("PRESENT"); attendanceDAO.updateAttendance(presentRecord); throw new AssertionError("closed session records must be read-only"); }
            catch (IllegalStateException expected) { }
            try { attendanceDAO.markAttendance(new Attendance(0, presentStudent.getStudentId(), session.getSessionId(), "PRESENT", null)); throw new AssertionError("closed sessions reject new attendance"); }
            catch (IllegalStateException expected) { }
            System.out.println("AttendanceDAO integration checks passed.");
        } finally {
            cleanup(studentDAO, teacherDAO, courseDAO, studentCourseDAO, sessionDAO, attendanceDAO, token);
        }
    }

    private static Student createStudent(String token, String suffix) {
        return new Student(0, "Attendance Test Student " + suffix + ' ' + token, "attendance." + suffix + '.' + token + "@example.test", "+20 100 000 0000", "Testing", 2026);
    }

    private static Teacher createTeacher(String token) {
        return new Teacher(0, "Attendance Test Teacher " + token, "attendance.teacher." + token + "@example.test",
                "+20 111 000 0000", "Testing", "attendance_teacher_" + token, "Attendance-teacher-" + token);
    }

    private static void cleanup(StudentDAO studentDAO, TeacherDAO teacherDAO, CourseDAO courseDAO,
            StudentCourseDAO studentCourseDAO, SessionDAO sessionDAO, AttendanceDAO attendanceDAO, String token)
            throws SQLException {
        List<Course> courses = courseDAO.searchCourses(token);
        List<Student> students = studentDAO.searchStudents(token);
        List<Teacher> teachers = teacherDAO.searchTeachers(token);

        for (Course course : courses) {
            for (Session session : sessionDAO.getSessionsByCourse(course.getCourseId())) {
                for (Attendance attendance : attendanceDAO.getAttendanceBySession(session.getSessionId())) {
                    attendanceDAO.deleteAttendance(attendance.getAttendanceId());
                }
                sessionDAO.deleteSession(session.getSessionId());
            }
            for (Student student : students) {
                if (studentCourseDAO.isStudentEnrolled(student.getStudentId(), course.getCourseId())) {
                    studentCourseDAO.removeStudentFromCourse(student.getStudentId(), course.getCourseId());
                }
            }
            for (Teacher assignedTeacher : courseDAO.getTeachersForCourse(course.getCourseId())) {
                courseDAO.removeTeacherFromCourse(course.getCourseId(), assignedTeacher.getTeacherId());
            }
            courseDAO.deleteCourse(course.getCourseId());
        }
        for (Student student : students) {
            studentDAO.deleteStudent(student.getStudentId());
        }
        for (Teacher teacher : teachers) {
            teacherDAO.deleteTeacher(teacher.getTeacherId());
        }
    }

    private static void expectDuplicate(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected duplicate attendance to be rejected.");
        } catch (SQLException expected) {
            require(expected.getMessage().contains("already exists"), "duplicate should have a clear error");
        }
    }

    private static void expectNotEnrolled(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected a non-enrolled student to be rejected.");
        } catch (SQLException expected) {
            require(expected.getMessage().contains("not enrolled"), "enrollment failure should be clear");
        }
    }

    private static void expectInvalidStatus(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected an unsupported attendance status to be rejected.");
        } catch (IllegalArgumentException expected) {
            // Expected status validation.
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
