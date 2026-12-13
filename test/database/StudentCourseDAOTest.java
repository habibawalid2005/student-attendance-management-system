package database;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import models.Course;
import models.Student;

/** Standalone integration check for student-course enrollments. */
public final class StudentCourseDAOTest {
    private StudentCourseDAOTest() {
    }

    public static void main(String[] args) throws Exception {
        StudentDAO studentDAO = new StudentDAO();
        CourseDAO courseDAO = new CourseDAO();
        StudentCourseDAO enrollmentDAO = new StudentCourseDAO();
        String token = UUID.randomUUID().toString().replace("-", "");
        Student firstStudent = createStudent(token, "one");
        Student secondStudent = createStudent(token, "two");
        Course firstCourse = new Course(0, "SC1-" + token, "Enrollment Course One " + token,
                "Enrollment test", 3);
        Course secondCourse = new Course(0, "SC2-" + token, "Enrollment Course Two " + token,
                "Enrollment test", 4);

        try {
            studentDAO.addStudent(firstStudent);
            studentDAO.addStudent(secondStudent);
            courseDAO.addCourse(firstCourse);
            courseDAO.addCourse(secondCourse);

            enrollmentDAO.enrollStudent(firstStudent.getStudentId(), firstCourse.getCourseId());
            enrollmentDAO.enrollStudent(secondStudent.getStudentId(), firstCourse.getCourseId());
            enrollmentDAO.enrollStudent(firstStudent.getStudentId(), secondCourse.getCourseId());

            require(enrollmentDAO.isStudentEnrolled(firstStudent.getStudentId(), firstCourse.getCourseId()),
                    "isStudentEnrolled should report an existing enrollment");
            require(!enrollmentDAO.isStudentEnrolled(secondStudent.getStudentId(), secondCourse.getCourseId()),
                    "isStudentEnrolled should report a missing enrollment");

            List<Student> firstCourseStudents = enrollmentDAO.getStudentsInCourse(firstCourse.getCourseId());
            require(firstCourseStudents.size() == 2, "one course should list multiple enrolled students");
            require(firstCourseStudents.stream().anyMatch(student -> student.getStudentId() == firstStudent.getStudentId()),
                    "getStudentsInCourse should return the first student");

            List<Course> firstStudentCourses = enrollmentDAO.getCoursesForStudent(firstStudent.getStudentId());
            require(firstStudentCourses.size() == 2, "one student should list multiple enrolled courses");
            require(firstStudentCourses.stream().anyMatch(course -> course.getCourseId() == secondCourse.getCourseId()),
                    "getCoursesForStudent should return the second course");
            require(enrollmentDAO.getCoursesForStudent(secondStudent.getStudentId()).size() == 1,
                    "second student should list the single enrolled course");

            List<StudentCourseDAO.Enrollment> allEnrollments = enrollmentDAO.getAllEnrollments();
            require(allEnrollments.stream().filter(enrollment -> enrollment.studentId() == firstStudent.getStudentId())
                    .count() == 2, "getAllEnrollments should return both first-student enrollments");
            require(allEnrollments.stream().allMatch(enrollment -> enrollment.studentCourseId() > 0
                    && enrollment.enrolledAt() != null), "enrollment rows should include generated values");

            expectDuplicate(() -> enrollmentDAO.enrollStudent(firstStudent.getStudentId(), firstCourse.getCourseId()));
            require(allEnrollmentsFor(firstStudent, firstCourse, enrollmentDAO) == 1,
                    "duplicate enrollment should not add a second row");

            expectInvalidArgument(() -> enrollmentDAO.enrollStudent(0, firstCourse.getCourseId()));
            expectInvalidArgument(() -> enrollmentDAO.enrollStudent(firstStudent.getStudentId(), -1));
            expectInvalidArgument(() -> enrollmentDAO.isStudentEnrolled(-1, firstCourse.getCourseId()));
            expectInvalidReference(() -> enrollmentDAO.enrollStudent(Long.MAX_VALUE, firstCourse.getCourseId()));
            expectInvalidReference(() -> enrollmentDAO.enrollStudent(firstStudent.getStudentId(), Long.MAX_VALUE));

            enrollmentDAO.removeStudentFromCourse(secondStudent.getStudentId(), firstCourse.getCourseId());
            require(!enrollmentDAO.isStudentEnrolled(secondStudent.getStudentId(), firstCourse.getCourseId()),
                    "removeStudentFromCourse should remove the enrollment");
            require(enrollmentDAO.getStudentsInCourse(firstCourse.getCourseId()).size() == 1,
                    "course student list should reflect enrollment removal");

            System.out.println("StudentCourseDAO integration checks passed.");
        } finally {
            cleanup(studentDAO, courseDAO, enrollmentDAO, token);
        }
    }

    private static Student createStudent(String token, String suffix) {
        return new Student(0, "Enrollment Test Student " + suffix + ' ' + token, "enrollment." + suffix + '.' + token + "@example.test", "+20 100 000 0000", "Testing", 2026);
    }

    private static long allEnrollmentsFor(Student student, Course course, StudentCourseDAO dao) throws SQLException {
        return dao.getAllEnrollments().stream()
                .filter(enrollment -> enrollment.studentId() == student.getStudentId()
                        && enrollment.courseId() == course.getCourseId())
                .count();
    }

    private static void cleanup(StudentDAO studentDAO, CourseDAO courseDAO,
            StudentCourseDAO enrollmentDAO, String token) throws SQLException {
        List<Student> students = studentDAO.searchStudents(token);
        List<Course> courses = courseDAO.searchCourses(token);
        for (Student student : students) {
            for (Course course : courses) {
                if (enrollmentDAO.isStudentEnrolled(student.getStudentId(), course.getCourseId())) {
                    enrollmentDAO.removeStudentFromCourse(student.getStudentId(), course.getCourseId());
                }
            }
        }
        for (Course course : courses) {
            courseDAO.deleteCourse(course.getCourseId());
        }
        for (Student student : students) {
            studentDAO.deleteStudent(student.getStudentId());
        }
    }

    private static void expectDuplicate(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected duplicate enrollment to be rejected.");
        } catch (SQLException expected) {
            require(expected.getMessage().contains("already enrolled"),
                    "duplicate enrollment should produce a clear error");
        }
    }

    private static void expectInvalidReference(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected an invalid foreign key to be rejected.");
        } catch (SQLException expected) {
            require(expected.getMessage().contains("does not exist"),
                    "invalid foreign key should produce a clear error");
        }
    }

    private static void expectInvalidArgument(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected a nonpositive ID to be rejected.");
        } catch (IllegalArgumentException expected) {
            // Expected invalid-ID guard.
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
