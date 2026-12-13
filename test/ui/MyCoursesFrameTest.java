package ui;

import database.*;
import java.util.Map;
import java.util.UUID;
import models.Course;
import models.Session;
import models.Student;
import models.Teacher;

public final class MyCoursesFrameTest {
    private MyCoursesFrameTest(){}
    public static void main(String[]args)throws Exception{
        String token=UUID.randomUUID().toString().replace("-","");Teacher teacher=new Teacher(0,"My Course Teacher "+token,"mycourse."+token+"@example.test","+20 111 000 0000","CS","mycourse_"+token,"Teacher-pass-"+token);Course course=new Course(0,"MYC-"+token,"My Course "+token,"Details",4),other=new Course(0,"MYX-"+token,"Other Course "+token,"",3);Student student=new Student(0,"My Course Student "+token,"mycourse.student."+token+"@example.test","+20 100 000 0000","CS",2026);Session session=null;
        String an="mycourses_admin_"+token,ap="Admin-pass-"+token;TeacherDAO td=new TeacherDAO();AdminAuthenticator auth=new AdminAuthenticator(Map.of(AdminAuthenticator.ADMIN_USERNAME_ENV,an,AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV,PasswordHasher.hash(ap)),td);var admin=auth.authenticate(an,ap);var cd=new CourseDAO();var sd=new StudentDAO();var ed=new StudentCourseDAO();var sess=new SessionDAO();
        try{td.addTeacher(teacher);cd.addCourse(course);cd.addCourse(other);cd.assignTeacherToCourse(course.getCourseId(),teacher.getTeacherId());sd.addStudent(student);ed.enrollStudent(student.getStudentId(),course.getCourseId());session=new Session(0,course.getCourseId(),teacher.getTeacherId(),"2027-05-10","09:00","10:00","OPEN");sess.createSession(session);var teacherUser=auth.authenticate(teacher.getUsername(),"Teacher-pass-"+token);var p=new MyCoursesFrame.SQLiteCourseProvider(auth,teacherUser,cd,ed,sess);var rows=p.getCourses();require(rows.size()==1&&rows.get(0).enrolledCount()==1&&rows.get(0).description().equals("Details"),"teacher sees course details and enrollment count");require(p.getSessions(course.getCourseId()).size()==1,"teacher sees available sessions and status");try{p.getSessions(other.getCourseId());throw new AssertionError("unassigned course must be denied");}catch(SecurityException expected){}auth.clearSession(teacherUser);System.out.println("MyCoursesFrame integration checks passed.");}
        finally{auth.clearSession(admin);if(session!=null){sess.deleteSession(session.getSessionId());}try{ed.removeStudentFromCourse(student.getStudentId(),course.getCourseId());}catch(Exception ignored){}if(student.getStudentId()>0)sd.deleteStudent(student.getStudentId());try{cd.removeTeacherFromCourse(course.getCourseId(),teacher.getTeacherId());}catch(Exception ignored){}if(course.getCourseId()>0)cd.deleteCourse(course.getCourseId());if(other.getCourseId()>0)cd.deleteCourse(other.getCourseId());if(teacher.getTeacherId()>0)td.deleteTeacher(teacher.getTeacherId());}
    }
    private static void require(boolean ok,String m){if(!ok)throw new AssertionError(m);}
}
