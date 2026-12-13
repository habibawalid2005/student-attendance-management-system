package ui;

import database.*;
import java.util.Map;
import java.util.UUID;
import models.Course;
import models.Student;

public final class EnrollmentsFrameTest {
    private EnrollmentsFrameTest(){}
    public static void main(String[]args)throws Exception{
        String token=UUID.randomUUID().toString().replace("-","");Course course=new Course(0,"ENR-"+token,"Enrollment "+token,"",3);Student student=new Student(0,"Enrollment Student "+token,"enr."+token+"@example.test","+20 100 000 0000","Software",2026);
        String name="enroll_admin_"+token,pass="Admin-pass-"+token;AdminAuthenticator auth=new AdminAuthenticator(Map.of(AdminAuthenticator.ADMIN_USERNAME_ENV,name,AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV,PasswordHasher.hash(pass)),new TeacherDAO());var user=auth.authenticate(name,pass);CourseDAO cd=new CourseDAO();StudentDAO sd=new StudentDAO();StudentCourseDAO ed=new StudentCourseDAO();
        try{cd.addCourse(course);sd.addStudent(student);var p=new EnrollmentsFrame.SQLiteEnrollmentProvider(auth,user,cd,sd,ed);p.enroll(student.getStudentId(),course.getCourseId());var roster=p.getRoster(course.getCourseId());require(roster.enrolled().stream().anyMatch(s->s.id()==student.getStudentId())&&roster.available().stream().noneMatch(s->s.id()==student.getStudentId()),"admin can enroll a student");p.remove(student.getStudentId(),course.getCourseId());require(!ed.isStudentEnrolled(student.getStudentId(),course.getCourseId()),"removal deletes the relationship");require(p.getRoster(course.getCourseId()).available().stream().anyMatch(s->s.id()==student.getStudentId()),"admin can remove enrollment");System.out.println("EnrollmentsFrame integration checks passed.");}
        finally{auth.clearSession(user);if(student.getStudentId()>0){if(course.getCourseId()>0&&ed.isStudentEnrolled(student.getStudentId(),course.getCourseId()))ed.removeStudentFromCourse(student.getStudentId(),course.getCourseId());sd.deleteStudent(student.getStudentId());}if(course.getCourseId()>0)cd.deleteCourse(course.getCourseId());}
    }
    private static void require(boolean ok,String m){if(!ok)throw new AssertionError(m);}
}
