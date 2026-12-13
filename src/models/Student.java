package models;

/** Java model for the students table. Field names use Java style and map directly to its columns. */
public class Student {
    private long studentId;
    private String name;
    private String email;
    private String phone;
    private String department;
    private int enrollmentYear;

    public Student() {
    }

    public Student(long studentId, String name, String email, String phone, String department,
            int enrollmentYear) {
        this.studentId = studentId;
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.department = department;
        this.enrollmentYear = enrollmentYear;
    }

    public long getStudentId() {
        return studentId;
    }

    public void setStudentId(long studentId) {
        this.studentId = studentId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getDepartment() {
        return department;
    }

    public void setDepartment(String department) {
        this.department = department;
    }

    public int getEnrollmentYear() {
        return enrollmentYear;
    }

    public void setEnrollmentYear(int enrollmentYear) {
        this.enrollmentYear = enrollmentYear;
    }

    @Override
    public String toString() {
        return "Student{studentId=" + studentId + ", name='" + name + "', email='" + email
                + "', department='" + department + "', enrollmentYear=" + enrollmentYear + '}';
    }
}
