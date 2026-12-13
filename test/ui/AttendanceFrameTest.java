package ui;

import database.*;
import database.AdminAuthenticator.AuthenticatedUser;
import java.util.*;
import models.Attendance;
import models.Course;
import models.Session;
import models.Student;
import models.Teacher;

public final class AttendanceFrameTest {
    private AttendanceFrameTest(){}
    public static void main(String[]args)throws Exception{
        String token=UUID.randomUUID().toString().replace("-","");StudentDAO sd=new StudentDAO();TeacherDAO td=new TeacherDAO();CourseDAO cd=new CourseDAO();StudentCourseDAO ed=new StudentCourseDAO();SessionDAO ses=new SessionDAO();AttendanceDAO ad=new AttendanceDAO();
        Teacher t=new Teacher(0,"Attendance "+token,"attendance."+token+"@example.test","+20 111 000 0000","Software","attendance_"+token,"Teacher-pass-"+token);
        Course c=new Course(0,"ATF-"+token,"Attendance Frame "+token,"",3),other=new Course(0,"ATX-"+token,"Other "+token,"",3);
        Student a=new Student(0,"Student A "+token,"a."+token+"@example.test","+20 100 000 0000","Software",2026),b=new Student(0,"Student B "+token,"b."+token+"@example.test","+20 100 000 0001","Software",2026);
        Session session=null;String adminName="attendance_admin_"+token,adminPass="Admin-pass-"+token;AdminAuthenticator auth=new AdminAuthenticator(Map.of(AdminAuthenticator.ADMIN_USERNAME_ENV,adminName,AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV,PasswordHasher.hash(adminPass)),td);AuthenticatedUser admin=auth.authenticate(adminName,adminPass),teacher=null;
        try{
            td.addTeacher(t);cd.addCourse(c);cd.addCourse(other);cd.assignTeacherToCourse(c.getCourseId(),t.getTeacherId());sd.addStudent(a);sd.addStudent(b);ed.enrollStudent(a.getStudentId(),c.getCourseId());ed.enrollStudent(b.getStudentId(),c.getCourseId());
            teacher=auth.authenticate(t.getUsername(),"Teacher-pass-"+token);session=new Session(0,c.getCourseId(),t.getTeacherId(),"2027-04-10","09:00","10:00","OPEN");ses.createSession(session);final long sessionId=session.getSessionId();
            var teacherP=new AttendanceFrame.SQLiteAttendanceProvider(auth,teacher,ad,ses,cd,ed);var adminP=new AttendanceFrame.SQLiteAttendanceProvider(auth,admin,ad,ses,cd,ed);
            require(teacherP.getCourses().size()==1,"teacher sees only assigned courses");require(teacherP.getSessions(c.getCourseId()).size()==1,"teacher sees assigned course sessions");
            expectSecurity(()->teacherP.getSessions(other.getCourseId()));
            AttendanceFrame.Roster roster=teacherP.getRoster(session.getSessionId());require(roster.students().size()==2,"teacher sees enrolled roster");
            Map<Long,String> marks=new LinkedHashMap<>();marks.put(a.getStudentId(),"PRESENT");marks.put(b.getStudentId(),"ABSENT");teacherP.save(session.getSessionId(),marks);
            marks.put(a.getStudentId(),"ABSENT");teacherP.save(session.getSessionId(),marks);
            require(ad.getAttendanceBySession(session.getSessionId()).size()==2,"repeated save updates rows without duplicates");require(ad.getAttendanceByStudentAndSession(a.getStudentId(),session.getSessionId()).getStatus().equals("ABSENT"),"open session marks can be edited");
            expectSecurity(()->ad.saveManualAttendanceBatchForTeacher(sessionId,marks,t.getTeacherId()+1000));
            require(adminP.getRoster(session.getSessionId()).students().size()==2,"Admin can review all session attendance");
            teacherP.close(sessionId);expectClosed(()->teacherP.save(sessionId,marks));
            try{ad.markAttendance(new Attendance(0,b.getStudentId(),session.getSessionId(),"PRESENT",null));throw new AssertionError("closed session is read-only");}catch(IllegalStateException expected){}
            require(adminP.getRoster(session.getSessionId()).students().size()==2,"Admin can still read closed session records");
            System.out.println("AttendanceFrame integration checks passed.");
        }finally{
            if(session!=null){for(Attendance r:ad.getAttendanceBySession(session.getSessionId()))ad.deleteAttendance(r.getAttendanceId());ses.deleteSession(session.getSessionId());}
            if(teacher!=null)auth.clearSession(teacher);auth.clearSession(admin);try{ed.removeStudentFromCourse(a.getStudentId(),c.getCourseId());}catch(Exception ignored){}try{ed.removeStudentFromCourse(b.getStudentId(),c.getCourseId());}catch(Exception ignored){}try{cd.removeTeacherFromCourse(c.getCourseId(),t.getTeacherId());}catch(Exception ignored){}if(a.getStudentId()>0)sd.deleteStudent(a.getStudentId());if(b.getStudentId()>0)sd.deleteStudent(b.getStudentId());if(c.getCourseId()>0)cd.deleteCourse(c.getCourseId());if(other.getCourseId()>0)cd.deleteCourse(other.getCourseId());if(t.getTeacherId()>0)td.deleteTeacher(t.getTeacherId());
        }
    }
    private static void expectSecurity(Work w)throws Exception{try{w.run();throw new AssertionError("unauthorized operation should fail");}catch(SecurityException expected){}}
    private static void expectClosed(Work w)throws Exception{try{w.run();throw new AssertionError("closed session should reject edit");}catch(IllegalStateException expected){}}
    @FunctionalInterface private interface Work{void run()throws Exception;}
    private static void require(boolean ok,String m){if(!ok)throw new AssertionError(m);}
}
