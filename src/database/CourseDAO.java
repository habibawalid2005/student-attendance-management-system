package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import models.Course;
import models.Teacher;

/** JDBC data access for courses and the course_teachers relationship. */
public class CourseDAO {
    private static final String COURSE_COLUMNS = "course_id, course_code, course_name, description, credit_hours";
    private static final String TEACHER_COLUMNS = "teacher_id, name, email, phone, department, username, password_hash";

    /** Inserts a course and sets its generated database ID. */
    public void addCourse(Course course) throws SQLException {
        Objects.requireNonNull(course, "course must not be null");
        String sql = "INSERT INTO courses (course_code, course_name, description, credit_hours) VALUES (?, ?, ?, ?)";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindCourse(statement, course, 1);
            statement.executeUpdate();
            try (ResultSet generatedKeys = statement.getGeneratedKeys()) {
                course.setCourseId(generatedKeys.next()
                        ? generatedKeys.getLong(1)
                        : readLastInsertId(connection));
            }
        } catch (SQLException exception) {
            throw translateCourseException(exception);
        }
    }

    /** Updates a persisted course. Duplicate course codes are rejected by SQLite. */
    public void updateCourse(Course course) throws SQLException {
        Objects.requireNonNull(course, "course must not be null");
        requirePositiveId(course.getCourseId(), "courseId");
        String sql = "UPDATE courses SET course_code = ?, course_name = ?, description = ?, credit_hours = ? "
                + "WHERE course_id = ?";

        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            bindCourse(statement, course, 1);
            statement.setLong(5, course.getCourseId());
            if (statement.executeUpdate() != 1) {
                throw new SQLException("No course found with ID " + course.getCourseId() + '.');
            }
        } catch (SQLException exception) {
            throw translateCourseException(exception);
        }
    }

    /** Deletes a course; SQLite prevents deletion while related rows exist. */
    public void deleteCourse(long courseId) throws SQLException {
        requirePositiveId(courseId, "courseId");
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement("DELETE FROM courses WHERE course_id = ?")) {
            statement.setLong(1, courseId);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("No course found with ID " + courseId + '.');
            }
        } catch (SQLException exception) {
            throw translateCourseException(exception);
        }
    }

    /** Returns all courses ordered by course code. */
    public List<Course> getAllCourses() throws SQLException {
        String sql = "SELECT " + COURSE_COLUMNS + " FROM courses ORDER BY course_code COLLATE NOCASE, course_id";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            return readCourses(resultSet);
        }
    }

    /** Returns a course by ID, or {@code null} when no matching course exists. */
    public Course getCourseById(long courseId) throws SQLException {
        requirePositiveId(courseId, "courseId");
        String sql = "SELECT " + COURSE_COLUMNS + " FROM courses WHERE course_id = ?";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, courseId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? readCourse(resultSet) : null;
            }
        }
    }

    /** Searches course code, name, and description. */
    public List<Course> searchCourses(String keyword) throws SQLException {
        String sql = "SELECT " + COURSE_COLUMNS + " FROM courses WHERE "
                + "instr(lower(course_code), lower(?)) > 0 OR instr(lower(course_name), lower(?)) > 0 OR "
                + "instr(lower(description), lower(?)) > 0 "
                + "ORDER BY course_code COLLATE NOCASE, course_id";
        String searchTerm = keyword == null ? "" : keyword.trim();

        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int parameter = 1; parameter <= 3; parameter++) {
                statement.setString(parameter, searchTerm);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                return readCourses(resultSet);
            }
        }
    }

    /** Assigns a teacher to a course; duplicate pairs are rejected by the schema. */
    public void assignTeacherToCourse(long courseId, long teacherId) throws SQLException {
        requirePositiveId(courseId, "courseId");
        requirePositiveId(teacherId, "teacherId");

        try (Connection connection = DBConnection.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO course_teachers (course_id, teacher_id) VALUES (?, ?)")) {
                statement.setLong(1, courseId);
                statement.setLong(2, teacherId);
                statement.executeUpdate();
                connection.commit();
            } catch (SQLException exception) {
                rollback(connection, exception);
                throw translateCourseException(exception);
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    /** Removes one course-teacher assignment. */
    public void removeTeacherFromCourse(long courseId, long teacherId) throws SQLException {
        requirePositiveId(courseId, "courseId");
        requirePositiveId(teacherId, "teacherId");
        String sql = "DELETE FROM course_teachers WHERE course_id = ? AND teacher_id = ?";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, courseId);
            statement.setLong(2, teacherId);
            if (statement.executeUpdate() != 1) {
                throw new SQLException("No teacher assignment exists for course " + courseId + " and teacher "
                        + teacherId + '.');
            }
        }
    }

    /** Returns all teachers assigned to a course. */
    public List<Teacher> getTeachersForCourse(long courseId) throws SQLException {
        requirePositiveId(courseId, "courseId");
        String sql = "SELECT t." + TEACHER_COLUMNS.replace(", ", ", t.")
                + " FROM teachers t JOIN course_teachers ct ON ct.teacher_id = t.teacher_id "
                + "WHERE ct.course_id = ? ORDER BY t.name COLLATE NOCASE, t.teacher_id";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, courseId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return readTeachers(resultSet);
            }
        }
    }

    /** Returns all courses assigned to a teacher. */
    public List<Course> getCoursesForTeacher(long teacherId) throws SQLException {
        requirePositiveId(teacherId, "teacherId");
        String sql = "SELECT c." + COURSE_COLUMNS.replace(", ", ", c.")
                + " FROM courses c JOIN course_teachers ct ON ct.course_id = c.course_id "
                + "WHERE ct.teacher_id = ? ORDER BY c.course_code COLLATE NOCASE, c.course_id";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, teacherId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return readCourses(resultSet);
            }
        }
    }

    private static void bindCourse(PreparedStatement statement, Course course, int firstParameter) throws SQLException {
        statement.setString(firstParameter, course.getCourseCode());
        statement.setString(firstParameter + 1, course.getCourseName());
        statement.setString(firstParameter + 2, course.getDescription());
        if (course.getCreditHours() == null) {
            statement.setNull(firstParameter + 3, Types.INTEGER);
        } else {
            statement.setInt(firstParameter + 3, course.getCreditHours());
        }
    }

    private static List<Course> readCourses(ResultSet resultSet) throws SQLException {
        List<Course> courses = new ArrayList<>();
        while (resultSet.next()) {
            courses.add(readCourse(resultSet));
        }
        return courses;
    }

    private static Course readCourse(ResultSet resultSet) throws SQLException {
        int creditHours = resultSet.getInt("credit_hours");
        Integer nullableCreditHours = resultSet.wasNull() ? null : creditHours;
        return new Course(
                resultSet.getLong("course_id"),
                resultSet.getString("course_code"),
                resultSet.getString("course_name"),
                resultSet.getString("description"),
                nullableCreditHours);
    }

    private static List<Teacher> readTeachers(ResultSet resultSet) throws SQLException {
        List<Teacher> teachers = new ArrayList<>();
        while (resultSet.next()) {
            teachers.add(new Teacher(
                    resultSet.getLong("teacher_id"),
                    resultSet.getString("name"),
                    resultSet.getString("email"),
                    resultSet.getString("phone"),
                    resultSet.getString("department"),
                    resultSet.getString("username"),
                    resultSet.getString("password_hash")));
        }
        return teachers;
    }

    private static long readLastInsertId(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT last_insert_rowid()");
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("SQLite did not return the generated course ID.");
            }
            return resultSet.getLong(1);
        }
    }

    private static void requirePositiveId(long id, String fieldName) {
        if (id <= 0) {
            throw new IllegalArgumentException(fieldName + " must be a positive database ID.");
        }
    }

    private static void rollback(Connection connection, SQLException originalException) {
        try {
            connection.rollback();
        } catch (SQLException rollbackException) {
            originalException.addSuppressed(rollbackException);
        }
    }

    private static SQLException translateCourseException(SQLException exception) {
        String message = exception.getMessage();
        if (message == null) {
            return exception;
        }
        String lowercaseMessage = message.toLowerCase();
        if (lowercaseMessage.contains("unique constraint failed: courses.course_code")) {
            return new SQLException("A course with this course code already exists.", exception);
        }
        if (lowercaseMessage.contains("unique constraint failed: course_teachers.course_id")) {
            return new SQLException("This teacher is already assigned to this course.", exception);
        }
        if (lowercaseMessage.contains("foreign key constraint failed")) {
            return new SQLException("The course or teacher ID is invalid or still referenced by related records.",
                    exception);
        }
        return exception;
    }
}
