package ui;

import database.AdminAuthenticator;
import database.PasswordHasher;
import database.StudentDAO;
import database.TeacherDAO;
import java.awt.GraphicsEnvironment;
import java.util.Map;
import java.util.UUID;
import javax.swing.SwingUtilities;

public final class StudentsFrameTest {
    private StudentsFrameTest() { }
    public static void main(String[] args)throws Exception{
        String token=UUID.randomUUID().toString().replace("-","");String username="student_admin_"+token,password="Admin-pass-"+token;
        AdminAuthenticator auth=new AdminAuthenticator(Map.of(AdminAuthenticator.ADMIN_USERNAME_ENV,username,AdminAuthenticator.ADMIN_PASSWORD_HASH_ENV,PasswordHasher.hash(password)),new TeacherDAO());
        var admin=auth.authenticate(username,password);var provider=new StudentsFrame.SQLiteStudentDataProvider(auth,admin,new StudentDAO());
        long id=0;
        try{
            var added=provider.add(new StudentsFrame.StudentInput("Student "+token,"student."+token+"@example.test","+20 100 000 0000","Software",2026));id=added.studentId();
            final long studentId=id;
            require(studentId>0,"student creation succeeds without student credentials");
            provider.update(studentId,new StudentsFrame.StudentInput("Updated "+token,added.email(),added.phone(),"Network",2025));
            require(provider.getAll().stream().anyMatch(s->s.studentId()==studentId&&s.department().equals("Network")),"student editing persists");
            require(provider.search(token).stream().anyMatch(s->s.studentId()==studentId),"student search works");
            require(provider.getAll().stream().anyMatch(s->s.studentId()==studentId),
                    "student management reads persisted student records");
            if (!GraphicsEnvironment.isHeadless()) {
                StudentsFrame[] opened = new StudentsFrame[1];
                SwingUtilities.invokeAndWait(() -> {
                    opened[0] = new StudentsFrame(auth, admin);
                    opened[0].setVisible(true);
                });
                try {
                    require(opened[0].isVisible(), "StudentsFrame should open without a constructor exception");
                } finally {
                    SwingUtilities.invokeAndWait(opened[0]::dispose);
                }
            }
            auth.clearSession(admin);
            try{provider.getAll();throw new AssertionError("expired sessions must be rejected");}catch(ProtectedSession.ExpiredSessionException expected){}
            System.out.println("StudentsFrame integration checks passed.");
        }finally{auth.clearSession(admin);if(id>0)new StudentDAO().deleteStudent(id);}
    }
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
