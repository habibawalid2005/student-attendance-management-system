package database;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import models.Course;
import models.Teacher;

/** Standalone integration check for course CRUD and teacher assignments. */
public final class CourseDAOTest {
    private CourseDAOTest() {
    }

    public static void main(String[] args) throws Exception {
        CourseDAO courseDAO = new CourseDAO();
        TeacherDAO teacherDAO = new TeacherDAO();
        String token = UUID.randomUUID().toString().replace("-", "");
        Course firstCourse = new Course(0, "C1-" + token, "Course One " + token, "Initial course", 3);
        Course secondCourse = new Course(0, "C2-" + token, "Course Two " + token, null, null);
        Teacher firstTeacher = createTeacher(token, "one");
        Teacher secondTeacher = createTeacher(token, "two");
        Teacher thirdTeacher = createTeacher(token, "three");

        try {
            teacherDAO.addTeacher(firstTeacher);
            teacherDAO.addTeacher(secondTeacher);
            teacherDAO.addTeacher(thirdTeacher);

            courseDAO.addCourse(firstCourse);
            courseDAO.addCourse(secondCourse);
            require(firstCourse.getCourseId() > 0 && secondCourse.getCourseId() > 0,
                    "addCourse should set generated IDs");

            Course loaded = courseDAO.getCourseById(firstCourse.getCourseId());
            require(loaded != null && loaded.getCourseName().equals(firstCourse.getCourseName()),
                    "getCourseById should retrieve the inserted course");
            require(courseDAO.getAllCourses().stream().anyMatch(course -> course.getCourseId() == firstCourse.getCourseId()),
                    "getAllCourses should include the inserted course");
            require(courseDAO.searchCourses(token).size() >= 2, "searchCourses should find both test courses");

            loaded.setCourseName("Updated Course " + token);
            loaded.setDescription("Updated description");
            loaded.setCreditHours(null);
            courseDAO.updateCourse(loaded);
            Course updated = courseDAO.getCourseById(firstCourse.getCourseId());
            require(updated.getCourseName().equals("Updated Course " + token), "updateCourse should save changes");
            require(updated.getDescription().equals("Updated description"), "updateCourse should save description");
            require(updated.getCreditHours() == null, "nullable credit_hours should round-trip as null");

            courseDAO.assignTeacherToCourse(firstCourse.getCourseId(), firstTeacher.getTeacherId());
            courseDAO.assignTeacherToCourse(firstCourse.getCourseId(), secondTeacher.getTeacherId());
            courseDAO.assignTeacherToCourse(secondCourse.getCourseId(), firstTeacher.getTeacherId());
            require(courseDAO.getTeachersForCourse(firstCourse.getCourseId()).size() == 2,
                    "one course should support multiple teachers");
            List<Course> firstTeacherCourses = courseDAO.getCoursesForTeacher(firstTeacher.getTeacherId());
            require(firstTeacherCourses.size() == 2, "one teacher should support multiple courses");
            require(firstTeacherCourses.stream().anyMatch(course -> course.getCourseId() == secondCourse.getCourseId()),
                    "getCoursesForTeacher should return the assigned second course");

            expectDuplicateAssignment(() -> courseDAO.assignTeacherToCourse(
                    firstCourse.getCourseId(), firstTeacher.getTeacherId()));
            require(courseDAO.getTeachersForCourse(firstCourse.getCourseId()).size() == 2,
                    "duplicate assignment attempt should not create another relationship");

            courseDAO.removeTeacherFromCourse(firstCourse.getCourseId(), secondTeacher.getTeacherId());
            require(courseDAO.getTeachersForCourse(firstCourse.getCourseId()).size() == 1,
                    "removeTeacherFromCourse should remove the selected relationship");
            require(courseDAO.getCoursesForTeacher(secondTeacher.getTeacherId()).isEmpty(),
                    "removed teacher should no longer list that course");

            expectDuplicateCourseCode(() -> courseDAO.addCourse(
                    new Course(0, firstCourse.getCourseCode(), "Duplicate course", null, null)));
            expectInvalidId(() -> courseDAO.assignTeacherToCourse(0, firstTeacher.getTeacherId()));

            courseDAO.removeTeacherFromCourse(firstCourse.getCourseId(), firstTeacher.getTeacherId());
            courseDAO.removeTeacherFromCourse(secondCourse.getCourseId(), firstTeacher.getTeacherId());
            courseDAO.deleteCourse(firstCourse.getCourseId());
            courseDAO.deleteCourse(secondCourse.getCourseId());
            require(courseDAO.getCourseById(firstCourse.getCourseId()) == null,
                    "deleteCourse should remove the course");
            System.out.println("CourseDAO integration checks passed.");
        } finally {
            cleanup(courseDAO, teacherDAO, token);
        }
    }

    private static Teacher createTeacher(String token, String suffix) {
        return new Teacher(0, "Course DAO Teacher " + suffix + ' ' + token,
                "course.dao." + suffix + '.' + token + "@example.test", "+20 100 000 0000",
                "Testing", "course_dao_" + suffix + '_' + token, "Course-pass-" + token + suffix);
    }

    private static void cleanup(CourseDAO courseDAO, TeacherDAO teacherDAO, String token) throws SQLException {
        for (Course course : courseDAO.searchCourses(token)) {
            for (Teacher teacher : courseDAO.getTeachersForCourse(course.getCourseId())) {
                courseDAO.removeTeacherFromCourse(course.getCourseId(), teacher.getTeacherId());
            }
            courseDAO.deleteCourse(course.getCourseId());
        }
        for (Teacher teacher : teacherDAO.searchTeachers(token)) {
            teacherDAO.deleteTeacher(teacher.getTeacherId());
        }
    }

    private static void expectDuplicateAssignment(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected duplicate course-teacher assignment to be rejected.");
        } catch (SQLException expected) {
            require(expected.getMessage().contains("already assigned"),
                    "duplicate assignment should produce a clear error");
        }
    }

    private static void expectDuplicateCourseCode(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected duplicate course code to be rejected.");
        } catch (SQLException expected) {
            require(expected.getMessage().contains("course code already exists"),
                    "duplicate course code should produce a clear error");
        }
    }

    private static void expectInvalidId(SqlAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected nonpositive ID to be rejected.");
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
