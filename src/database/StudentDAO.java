package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import models.Student;

/** JDBC data access for student records. Students do not have application accounts. */
public class StudentDAO {
    private static final String STUDENT_COLUMNS = "student_id, name, email, phone, department, enrollment_year";

    public void addStudent(Student student) throws SQLException {
        Objects.requireNonNull(student, "student must not be null");
        String sql = "INSERT INTO students (name,email,phone,department,enrollment_year) VALUES (?,?,?,?,?)";
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindStudent(statement, student, 1);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                student.setStudentId(keys.next() ? keys.getLong(1) : lastInsertId(connection));
            }
        } catch (SQLException exception) { throw translate(exception); }
    }

    public void updateStudent(Student student) throws SQLException {
        Objects.requireNonNull(student, "student must not be null");
        if (student.getStudentId() <= 0) throw new IllegalArgumentException("A persisted student ID is required.");
        String sql = "UPDATE students SET name=?,email=?,phone=?,department=?,enrollment_year=? WHERE student_id=?";
        try (Connection connection = DBConnection.getConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            bindStudent(statement, student, 1);
            statement.setLong(6, student.getStudentId());
            if (statement.executeUpdate() != 1) throw new SQLException("No student found with ID " + student.getStudentId() + '.');
        } catch (SQLException exception) { throw translate(exception); }
    }

    public void deleteStudent(long studentId) throws SQLException {
        try (Connection connection = DBConnection.getConnection();
                PreparedStatement statement = connection.prepareStatement("DELETE FROM students WHERE student_id=?")) {
            statement.setLong(1, studentId);
            if (statement.executeUpdate() != 1) throw new SQLException("No student found with ID " + studentId + '.');
        }
    }

    public List<Student> getAllStudents() throws SQLException {
        return query("SELECT " + STUDENT_COLUMNS + " FROM students ORDER BY student_id", null);
    }

    public Student getStudentById(long id) throws SQLException {
        List<Student> found = query("SELECT " + STUDENT_COLUMNS + " FROM students WHERE student_id=?", id);
        return found.isEmpty() ? null : found.get(0);
    }

    public List<Student> searchStudents(String keyword) throws SQLException {
        String sql = "SELECT " + STUDENT_COLUMNS + " FROM students WHERE instr(lower(name),lower(?))>0 "
                + "OR instr(lower(email),lower(?))>0 OR instr(lower(phone),lower(?))>0 "
                + "OR instr(lower(department),lower(?))>0 ORDER BY name COLLATE NOCASE,student_id";
        String term = keyword == null ? "" : keyword.trim();
        try (Connection connection = DBConnection.getConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 1; i <= 4; i++) statement.setString(i, term);
            try (ResultSet result = statement.executeQuery()) { return readStudents(result); }
        }
    }

    private static List<Student> query(String sql, Long id) throws SQLException {
        try (Connection connection = DBConnection.getConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            if (id != null) statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) { return readStudents(result); }
        }
    }

    private static List<Student> readStudents(ResultSet result) throws SQLException {
        List<Student> rows = new ArrayList<>();
        while (result.next()) rows.add(new Student(result.getLong("student_id"), result.getString("name"),
                result.getString("email"), result.getString("phone"), result.getString("department"),
                result.getInt("enrollment_year")));
        return rows;
    }

    private static void bindStudent(PreparedStatement statement, Student student, int start) throws SQLException {
        statement.setString(start, student.getName());
        statement.setString(start + 1, student.getEmail());
        statement.setString(start + 2, student.getPhone());
        statement.setString(start + 3, student.getDepartment());
        statement.setInt(start + 4, student.getEnrollmentYear());
    }

    private static long lastInsertId(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery("SELECT last_insert_rowid()")) {
            if (!result.next()) throw new SQLException("SQLite did not return the generated student ID.");
            return result.getLong(1);
        }
    }

    private static SQLException translate(SQLException exception) {
        String message = exception.getMessage();
        if (message != null && message.toLowerCase().contains("unique constraint failed: students.email"))
            return new SQLException("A student with this email already exists.", exception);
        return exception;
    }
}
