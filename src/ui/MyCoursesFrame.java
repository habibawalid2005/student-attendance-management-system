package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import database.CourseDAO;
import database.SessionDAO;
import database.StudentCourseDAO;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.LongConsumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import models.Course;

/** Teacher view of assigned courses, rosters, and course sessions. */
@SuppressWarnings("serial")
public final class MyCoursesFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    private final AdminAuthenticator auth; private final AuthenticatedUser user; private final CourseProvider provider;
    private final LongConsumer attendanceOpener;
    private final DefaultTableModel courseModel=new DefaultTableModel(new Object[]{"Code","Course","Credits","Enrolled Students","Description"},0){@Override public boolean isCellEditable(int r,int c){return false;}};
    private final DefaultTableModel sessionModel=new DefaultTableModel(new Object[]{"Session ID","Date","Start","End","Status"},0){@Override public boolean isCellEditable(int r,int c){return false;}};
    private final JTable courses=new JTable(courseModel), sessions=new JTable(sessionModel);
    private final JLabel message=new JLabel("Your assigned courses.");
    private final JButton openAttendance=new JButton("Open Attendance Sessions");

    public MyCoursesFrame(AdminAuthenticator auth,AuthenticatedUser user){this(auth,user,new SQLiteCourseProvider(auth,user,new CourseDAO(),new StudentCourseDAO(),new SessionDAO()),null);}
    MyCoursesFrame(AdminAuthenticator auth,AuthenticatedUser user,LongConsumer attendanceOpener){this(auth,user,new SQLiteCourseProvider(auth,user,new CourseDAO(),new StudentCourseDAO(),new SessionDAO()),attendanceOpener);}
    MyCoursesFrame(AdminAuthenticator auth,AuthenticatedUser user,CourseProvider provider){this(auth,user,provider,null);}
    private MyCoursesFrame(AdminAuthenticator auth,AuthenticatedUser user,CourseProvider provider,LongConsumer attendanceOpener){
        super("My Courses");requireTeacher(auth,user);this.auth=auth;this.user=user;this.provider=provider;this.attendanceOpener=attendanceOpener;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);setMinimumSize(new Dimension(950,600));setSize(1120,720);setLocationRelativeTo(null);getContentPane().setBackground(UiTheme.BACKGROUND);setLayout(new BorderLayout());
        JPanel header=new JPanel(new BorderLayout());header.setBackground(UiTheme.NAVY);header.setBorder(BorderFactory.createEmptyBorder(20,26,20,26));JLabel title=new JLabel("My Courses");title.setForeground(UiTheme.WHITE);title.setFont(new Font("Segoe UI",Font.BOLD,24));header.add(title,BorderLayout.WEST);add(header,BorderLayout.NORTH);
        JPanel body=new JPanel(new BorderLayout(0,12));body.setBackground(UiTheme.BACKGROUND);body.setBorder(BorderFactory.createEmptyBorder(16,20,20,20));
        courses.setRowHeight(28);sessions.setRowHeight(28);UiTheme.styleTable(courses);UiTheme.styleTable(sessions);
        JPanel top=new JPanel(new BorderLayout());top.setBackground(UiTheme.WHITE);top.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.BORDER),BorderFactory.createEmptyBorder(10,10,10,10)));JLabel courseHeading=new JLabel("Assigned courses");courseHeading.setForeground(UiTheme.DARK_BLUE);courseHeading.setFont(new Font("Segoe UI",Font.BOLD,14));top.add(courseHeading,BorderLayout.NORTH);top.add(new JScrollPane(courses),BorderLayout.CENTER);top.setPreferredSize(new Dimension(900,240));body.add(top,BorderLayout.NORTH);
        JPanel bottom=new JPanel(new BorderLayout(0,8));bottom.setBackground(UiTheme.WHITE);bottom.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.BORDER),BorderFactory.createEmptyBorder(10,10,10,10)));JLabel sessionHeading=new JLabel("Available sessions");sessionHeading.setForeground(UiTheme.DARK_BLUE);sessionHeading.setFont(new Font("Segoe UI",Font.BOLD,14));bottom.add(sessionHeading,BorderLayout.NORTH);bottom.add(new JScrollPane(sessions),BorderLayout.CENTER);JPanel actions=new JPanel(new BorderLayout());actions.setOpaque(false);message.setForeground(UiTheme.SECONDARY_TEXT);actions.add(message,BorderLayout.CENTER);UiTheme.styleButton(openAttendance,UiTheme.BLUE,UiTheme.WHITE);actions.add(openAttendance,BorderLayout.EAST);bottom.add(actions,BorderLayout.SOUTH);body.add(bottom,BorderLayout.CENTER);add(body,BorderLayout.CENTER);
        courses.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())loadSelectedSessions();});openAttendance.addActionListener(e->openAttendance());loadCourses();
    }
    static void requireTeacher(AdminAuthenticator auth,AuthenticatedUser user){ProtectedSession.requireActive(auth,user);if(user.role()!=Role.TEACHER||user.teacherId()==null||user.teacherId()<=0)throw new SecurityException("My Courses is available only to authenticated teachers.");}
    private void loadCourses(){run("Loading assigned courses",provider::getCourses,rows->{courseModel.setRowCount(0);rows.forEach(c->courseModel.addRow(new Object[]{c.code(),c.name(),c.credits()==null?"—":c.credits(),c.enrolledCount(),c.description()==null?"":c.description()}));if(!rows.isEmpty())courses.setRowSelectionInterval(0,0);else message.setText("No courses are assigned to your account.");});}
    private void loadSelectedSessions(){int row=courses.getSelectedRow();sessionModel.setRowCount(0);if(row<0)return;String code=String.valueOf(courseModel.getValueAt(courses.convertRowIndexToModel(row),0));CourseRow c=provider.findCached(code);if(c==null)return;run("Loading sessions",()->provider.getSessions(c.courseId()),rows->{rows.forEach(s->sessionModel.addRow(new Object[]{s.id(),s.date(),s.start(),s.end(),s.status()}));message.setText(c.enrolledCount()+" enrolled students · "+rows.size()+" sessions");});}
    private void openAttendance(){int row=courses.getSelectedRow();if(row<0){message.setText("Select a course first.");return;}CourseRow selected=provider.findCached(String.valueOf(courseModel.getValueAt(courses.convertRowIndexToModel(row),0)));if(selected==null){message.setText("The course is no longer assigned to your account.");return;}if(attendanceOpener!=null)attendanceOpener.accept(selected.courseId());else new AttendanceFrame(auth,user,selected.courseId()).setVisible(true);}
    private <T>void run(String title,Work<T>w,Done<T>d){setEnabled(false);new SwingWorker<T,Void>(){@Override protected T doInBackground()throws Exception{return w.run();}@Override protected void done(){setEnabled(true);try{d.accept(get());}catch(InterruptedException e){Thread.currentThread().interrupt();error(title+" was interrupted.");}catch(ExecutionException e){error(e.getCause()==null?title+" failed.":e.getCause().getMessage());}}}.execute();}
    private void error(String text){if(ProtectedSession.closeIfExpired(this,text,"My Courses"))return;JOptionPane.showMessageDialog(this,text,"My Courses",JOptionPane.ERROR_MESSAGE);message.setText(text);}
    @FunctionalInterface private interface Work<T>{T run()throws Exception;}@FunctionalInterface private interface Done<T>{void accept(T t);}
    record CourseRow(long courseId,String code,String name,String description,Integer credits,int enrolledCount){}
    record SessionRow(long id,String date,String start,String end,String status){}
    interface CourseProvider{List<CourseRow>getCourses()throws Exception;CourseRow findCached(String code);List<SessionRow>getSessions(long courseId)throws Exception;}
    static final class SQLiteCourseProvider implements CourseProvider{
        private final AdminAuthenticator auth;private final AuthenticatedUser user;private final CourseDAO courses;private final StudentCourseDAO enrollments;private final SessionDAO sessions;private volatile List<CourseRow>cache=List.of();
        SQLiteCourseProvider(AdminAuthenticator a,AuthenticatedUser u,CourseDAO c,StudentCourseDAO e,SessionDAO s){requireTeacher(a,u);auth=a;user=u;courses=c;enrollments=e;sessions=s;}
        @Override public List<CourseRow>getCourses()throws SQLException{return ProtectedSession.execute(auth,user,()->{cache=courses.getCoursesForTeacher(user.teacherId()).stream().map(c->{try{return new CourseRow(c.getCourseId(),c.getCourseCode(),c.getCourseName(),c.getDescription(),c.getCreditHours(),enrollments.getStudentsInCourse(c.getCourseId()).size());}catch(SQLException e){throw new java.util.concurrent.CompletionException(e);}}).toList();return cache;});}
        @Override public CourseRow findCached(String code){return cache.stream().filter(c->c.code().equals(code)).findFirst().orElse(null);}
        @Override public List<SessionRow>getSessions(long id)throws SQLException{return ProtectedSession.execute(auth,user,()->{if(cache.stream().noneMatch(c->c.courseId()==id))throw new SecurityException("This course is not assigned to your account.");return sessions.getSessionsByCourse(id).stream().map(s->new SessionRow(s.getSessionId(),s.getSessionDate(),s.getStartTime(),s.getEndTime(),s.getStatus())).toList();});}
    }
}
