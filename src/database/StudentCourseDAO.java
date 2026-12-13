package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import models.Course;
import models.Student;

/** JDBC data access for student-to-course enrollments. */
public class StudentCourseDAO {
    private static final String STUDENT_COLUMNS = "s.student_id AS student_id, s.name AS name, s.email AS email, "
            + "s.phone AS phone, s.department AS department, s.enrollment_year AS enrollment_year";
    private static final String COURSE_COLUMNS = "c.course_id AS course_id, c.course_code AS course_code, "
            + "c.course_name AS course_name, c.description AS description, c.credit_hours AS credit_hours";

    /** Enrolls a student in a course. The schema rejects duplicate pairs. */
    public void enrollStudent(long studentId, long courseId) throws SQLException {
        requirePositiveId(studentId, "studentId");
        requirePositiveId(courseId, "courseId");
        String sql = "INSERT INTO student_courses (student_id, course_id) VALUES (?, ?)";

        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, studentId);
            statement.setLong(2, courseId);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw translateEnrollmentException(exception);
        }
    }

    /** Removes an enrollment; throws SQLException if no matching enrollment exists. */
    public void removeStudentFromCourse(long studentId, long courseId) throws SQLException {
        requirePositiveId(studentId, "studentId");
        requirePositiveId(courseId, "courseId");
        try (Connection connection = DBConnection.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT 1 FROM attendance a JOIN sessions s ON s.session_id=a.session_id "
                                + "WHERE a.student_id=? AND s.course_id=? LIMIT 1")) {
                    statement.setLong(1, studentId); statement.setLong(2, courseId);
                    try (ResultSet result = statement.executeQuery()) {
                        if (result.next()) throw new SQLException("This enrollment has attendance history and cannot be removed.");
                    }
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM student_courses WHERE student_id=? AND course_id=?")) {
                    statement.setLong(1, studentId); statement.setLong(2, courseId);
                    if (statement.executeUpdate() != 1) throw new SQLException("No enrollment exists for student " + studentId + " and course " + courseId + '.');
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    /** Returns all students enrolled in the specified course. */
    public List<Student> getStudentsInCourse(long courseId) throws SQLException {
        requirePositiveId(courseId, "courseId");
        String sql = "SELECT " + STUDENT_COLUMNS
                + " FROM students s JOIN student_courses sc ON sc.student_id = s.student_id "
                + "WHERE sc.course_id = ? ORDER BY s.name COLLATE NOCASE, s.student_id";

        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, courseId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return readStudents(resultSet);
            }
        }
    }

    /** Returns all courses in which the specified student is enrolled. */
    public List<Course> getCoursesForStudent(long studentId) throws SQLException {
        requirePositiveId(studentId, "studentId");
        String sql = "SELECT " + COURSE_COLUMNS
                + " FROM courses c JOIN student_courses sc ON sc.course_id = c.course_id "
                + "WHERE sc.student_id = ? ORDER BY c.course_code COLLATE NOCASE, c.course_id";

        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, studentId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return readCourses(resultSet);
            }
        }
    }

    /** Returns whether a student-course enrollment currently exists. */
    public boolean isStudentEnrolled(long studentId, long courseId) throws SQLException {
        requirePositiveId(studentId, "studentId");
        requirePositiveId(courseId, "courseId");
        String sql = "SELECT 1 FROM student_courses WHERE student_id = ? AND course_id = ?";

        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, studentId);
            statement.setLong(2, courseId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    /** Returns every enrollment row, including its generated ID and enrollment timestamp. */
    public List<Enrollment> getAllEnrollments() throws SQLException {
        String sql = "SELECT student_course_id, student_id, course_id, enrolled_at "
                + "FROM student_courses ORDER BY student_course_id";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            List<Enrollment> enrollments = new ArrayList<>();
            while (resultSet.next()) {
                enrollments.add(new Enrollment(
                        resultSet.getLong("student_course_id"),
                        resultSet.getLong("student_id"),
                        resultSet.getLong("course_id"),
                        resultSet.getString("enrolled_at")));
            }
            return enrollments;
        }
    }

    private static List<Student> readStudents(ResultSet resultSet) throws SQLException {
        List<Student> students = new ArrayList<>();
        while (resultSet.next()) {
            students.add(new Student(
                    resultSet.getLong("student_id"),
                    resultSet.getString("name"),
                    resultSet.getString("email"),
                    resultSet.getString("phone"),
                    resultSet.getString("department"),
                    resultSet.getInt("enrollment_year")));
        }
        return students;
    }

    private static List<Course> readCourses(ResultSet resultSet) throws SQLException {
        List<Course> courses = new ArrayList<>();
        while (resultSet.next()) {
            int creditHours = resultSet.getInt("credit_hours");
            Integer nullableCreditHours = resultSet.wasNull() ? null : creditHours;
            courses.add(new Course(
                    resultSet.getLong("course_id"),
                    resultSet.getString("course_code"),
                    resultSet.getString("course_name"),
                    resultSet.getString("description"),
                    nullableCreditHours));
        }
        return courses;
    }

    private static void requirePositiveId(long id, String fieldName) {
        if (id <= 0) {
            throw new IllegalArgumentException(fieldName + " must be a positive database ID.");
        }
    }

    private static SQLException translateEnrollmentException(SQLException exception) {
        String message = exception.getMessage();
        if (message == null) {
            return exception;
        }
        String lowercaseMessage = message.toLowerCase();
        if (lowercaseMessage.contains("unique constraint failed: student_courses.student_id")) {
            return new SQLException("The student is already enrolled in this course.", exception);
        }
        if (lowercaseMessage.contains("foreign key constraint failed")) {
            return new SQLException("The student or course ID does not exist.", exception);
        }
        return exception;
    }

    /** One row from student_courses; uses a nested record to avoid another model class. */
    public record Enrollment(long studentCourseId, long studentId, long courseId, String enrolledAt) {
    }
}
