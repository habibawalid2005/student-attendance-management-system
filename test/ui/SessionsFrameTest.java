package ui;

import database.*;
import database.AdminAuthenticator.AuthenticatedUser;
import java.util.*;
import models.Course;
import models.Session;
import models.Teacher;

public final class SessionsFrameTest {
    private SessionsFrameTest(){}
    public static void main(String[]args)throws Exception{
        String token=UUID.randomUUID().toString().replace("-","");CourseDAO cd=new CourseDAO();TeacherDAO td=new TeacherDAO();SessionDAO sd=new SessionDAO();
        Course c=new Course(0,"SFT-"+token,"Session UI "+token,"",3);Teacher t=new Teacher(0,"Session UI "+token,"session.ui."+token+"@example.test","+20 111 000 0000","Software","session_ui_"+token,"Pass-"+token);Session s=null;
        String au="session_admin_"+token,ap="Admin-pass-"+token;AdminAuthenticator auth=new AdminAuthenticator(Map.of(AdminAuthenticator.ADMIN_USERNAME_ENV,au,AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV,PasswordHasher.hash(ap)),td);AuthenticatedUser admin=auth.authenticate(au,ap),teacher=null;
        try{
            cd.addCourse(c);td.addTeacher(t);cd.assignTeacherToCourse(c.getCourseId(),t.getTeacherId());teacher=auth.authenticate(t.getUsername(),"Pass-"+token);
            var adminP=new SessionsFrame.SQLiteSessionProvider(auth,admin,sd,cd,td);var teacherP=new SessionsFrame.SQLiteSessionProvider(auth,teacher,sd,cd,td);
            s=new Session(0,c.getCourseId(),t.getTeacherId(),"2027-03-04","09:00","10:00","OPEN");adminP.create(s);final long sessionId=s.getSessionId();
            require(adminP.getInitial().stream().anyMatch(r->r.id()==sessionId)&&teacherP.getInitial().stream().anyMatch(r->r.id()==sessionId),"both roles see applicable sessions");
            expectSecurity(()->teacherP.create(new Session(0,c.getCourseId(),t.getTeacherId(),"2027-03-05","09:00","10:00","OPEN")));
            teacherP.close(s.getSessionId());require(sd.getSessionById(s.getSessionId()).getStatus().equals("CLOSED"),"assigned teacher can close session");
            expectSecurity(()->teacherP.delete(sessionId));
            adminP.update(s.getSessionId(),new Session(s.getSessionId(),c.getCourseId(),t.getTeacherId(),"2027-03-04","11:00","12:00","OPEN"));
            require(sd.getSessionById(s.getSessionId()).getStartTime().equals("11:00"),"Admin can edit session");
            adminP.delete(s.getSessionId());s=null;
            System.out.println("SessionsFrame integration checks passed.");
        }finally{if(s!=null)try{sd.deleteSession(s.getSessionId());}catch(Exception ignored){}if(teacher!=null)auth.clearSession(teacher);auth.clearSession(admin);try{cd.removeTeacherFromCourse(c.getCourseId(),t.getTeacherId());}catch(Exception ignored){}if(c.getCourseId()>0)cd.deleteCourse(c.getCourseId());if(t.getTeacherId()>0)td.deleteTeacher(t.getTeacherId());}
    }
    private static void expectSecurity(Work w)throws Exception{try{w.run();throw new AssertionError("operation must be denied");}catch(SecurityException expected){}}
    @FunctionalInterface private interface Work{void run()throws Exception;}
    private static void require(boolean ok,String m){if(!ok)throw new AssertionError(m);}
}
