package models;

/** Java model for the courses table. */
public class Course {
    private long courseId;
    private String courseCode;
    private String courseName;
    private String description;
    private Integer creditHours;

    public Course() {
    }

    public Course(long courseId, String courseCode, String courseName, String description, Integer creditHours) {
        this.courseId = courseId;
        this.courseCode = courseCode;
        this.courseName = courseName;
        this.description = description;
        this.creditHours = creditHours;
    }

    public long getCourseId() {
        return courseId;
    }

    public void setCourseId(long courseId) {
        this.courseId = courseId;
    }

    public String getCourseCode() {
        return courseCode;
    }

    public void setCourseCode(String courseCode) {
        this.courseCode = courseCode;
    }

    public String getCourseName() {
        return courseName;
    }

    public void setCourseName(String courseName) {
        this.courseName = courseName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getCreditHours() {
        return creditHours;
    }

    public void setCreditHours(Integer creditHours) {
        this.creditHours = creditHours;
    }

    @Override
    public String toString() {
        return "Course{courseId=" + courseId + ", courseCode='" + courseCode + "', courseName='" + courseName
                + "', creditHours=" + creditHours + '}';
    }
}
