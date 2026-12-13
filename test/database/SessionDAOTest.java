package database;

import java.util.UUID;
import models.Course;
import models.Session;
import models.Teacher;

public final class SessionDAOTest {
    private SessionDAOTest() { }
    public static void main(String[] args)throws Exception{
        var sd=new SessionDAO();var cd=new CourseDAO();var td=new TeacherDAO();String token=UUID.randomUUID().toString().replace("-","");
        var teacher=new Teacher(0,"Session Teacher "+token,"session."+token+"@example.test","+20 111 000 0000","Testing","session_teacher_"+token,"Session-pass-"+token);
        var unassigned=new Teacher(0,"Other Teacher "+token,"session.other."+token+"@example.test","+20 111 000 0001","Testing","session_other_"+token,"Session-pass-"+token);
        var course=new Course(0,"SES-"+token,"Session Course "+token,"session test",3);Session session=null;
        try{
            td.addTeacher(teacher);td.addTeacher(unassigned);cd.addCourse(course);cd.assignTeacherToCourse(course.getCourseId(),teacher.getTeacherId());
            session=new Session(0,course.getCourseId(),teacher.getTeacherId(),"2027-01-10","09:00","10:00","OPEN");sd.createSession(session);
            require(session.getSessionId()>0,"session gets an ID");require(sd.getSessionById(session.getSessionId()).getStatus().equals("OPEN"),"session saved");
            expectInvalid(()->sd.createSession(new Session(0,course.getCourseId(),unassigned.getTeacherId(),"2027-01-11","09:00","10:00","OPEN")));
            expectInvalid(()->sd.createSession(new Session(0,course.getCourseId(),teacher.getTeacherId(),"2027-01-11","10:00","09:00","OPEN")));
            sd.updateSessionStatusForTeacher(session.getSessionId(),teacher.getTeacherId(),"CLOSED");require(sd.getSessionById(session.getSessionId()).getStatus().equals("CLOSED"),"assigned teacher closes own session");
            try{sd.updateSessionStatusForTeacher(session.getSessionId(),unassigned.getTeacherId(),"CLOSED");throw new AssertionError("wrong teacher must be denied");}catch(java.sql.SQLException|SecurityException expected){}
            System.out.println("SessionDAO integration checks passed.");
        }finally{
            if(session!=null&&session.getSessionId()>0)sd.deleteSession(session.getSessionId());
            try{cd.removeTeacherFromCourse(course.getCourseId(),teacher.getTeacherId());}catch(Exception ignored){}
            if(course.getCourseId()>0)cd.deleteCourse(course.getCourseId());
            if(teacher.getTeacherId()>0)td.deleteTeacher(teacher.getTeacherId());if(unassigned.getTeacherId()>0)td.deleteTeacher(unassigned.getTeacherId());
        }
    }
    private static void expectInvalid(Action r)throws Exception{try{r.run();throw new AssertionError("invalid session should fail");}catch(IllegalArgumentException|java.sql.SQLException expected){}}
    @FunctionalInterface private interface Action{void run()throws Exception;}
    private static void require(boolean ok,String m){if(!ok)throw new AssertionError(m);}
}
