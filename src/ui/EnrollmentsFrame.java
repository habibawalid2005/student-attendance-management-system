package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.CourseDAO;
import database.StudentCourseDAO;
import database.StudentDAO;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;
import models.Course;
import models.Student;

/** Admin UI for enrolling and removing students from courses. */
@SuppressWarnings("serial")
public final class EnrollmentsFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    private final EnrollmentProvider provider;
    private final JComboBox<CourseOption> course = new JComboBox<>();
    private final DefaultListModel<StudentOption> availableModel = new DefaultListModel<>();
    private final DefaultListModel<StudentOption> enrolledModel = new DefaultListModel<>();
    private final JList<StudentOption> available = new JList<>(availableModel);
    private final JList<StudentOption> enrolled = new JList<>(enrolledModel);
    private final JButton add = button("Enroll selected student",UiTheme.BLUE,UiTheme.WHITE);
    private final JButton remove = button("Remove enrollment",new Color(0xB42318),UiTheme.WHITE);
    private final JButton reload = button("Reload",UiTheme.WHITE,UiTheme.NAVY);
    private final JLabel message = new JLabel("Select a course to manage its roster.");

    public EnrollmentsFrame(AdminAuthenticator auth,AuthenticatedUser user){this(auth,user,new SQLiteEnrollmentProvider(auth,user,new CourseDAO(),new StudentDAO(),new StudentCourseDAO()));}
    EnrollmentsFrame(AdminAuthenticator auth,AuthenticatedUser user,EnrollmentProvider provider){
        super("Course Enrollments");StudentsFrame.requireAdminSession(auth,user);this.provider=provider;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);setMinimumSize(new Dimension(900,600));setSize(1050,690);setLocationRelativeTo(null);getContentPane().setBackground(UiTheme.BACKGROUND);setLayout(new BorderLayout());
        JPanel header=new JPanel(new BorderLayout());header.setBackground(UiTheme.NAVY);header.setBorder(BorderFactory.createEmptyBorder(20,26,20,26));JLabel title=new JLabel("Course Enrollments");title.setForeground(UiTheme.WHITE);title.setFont(new Font("Segoe UI",Font.BOLD,24));header.add(title,BorderLayout.WEST);add(header,BorderLayout.NORTH);
        JPanel body=new JPanel(new BorderLayout(0,12));body.setBackground(UiTheme.BACKGROUND);body.setBorder(BorderFactory.createEmptyBorder(18,22,22,22));
        JPanel top=new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT,10,8));top.setBackground(UiTheme.WHITE);top.add(new JLabel("Course"));course.setPreferredSize(new Dimension(360,36));UiTheme.styleComboBox(course);top.add(course);top.add(reload);body.add(top,BorderLayout.NORTH);
        JPanel lists=new JPanel(new java.awt.GridLayout(1,2,14,0));lists.setOpaque(false);lists.add(listCard("Available students",available));lists.add(listCard("Enrolled students",enrolled));body.add(lists,BorderLayout.CENTER);
        JPanel bottom=new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT,10,6));bottom.setBackground(UiTheme.WHITE);bottom.add(add);bottom.add(remove);message.setForeground(UiTheme.SECONDARY_TEXT);bottom.add(message);body.add(bottom,BorderLayout.SOUTH);add(body,BorderLayout.CENTER);
        course.addActionListener(e->loadRoster());add.addActionListener(e->enroll());remove.addActionListener(e->unenroll());reload.addActionListener(e->loadCourses());loadCourses();
    }
    private static JPanel listCard(String title,JList<StudentOption> list){JPanel p=new JPanel(new BorderLayout(0,8));p.setBackground(UiTheme.WHITE);p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.BORDER),BorderFactory.createEmptyBorder(12,12,12,12)));JLabel label=new JLabel(title);label.setForeground(UiTheme.DARK_BLUE);label.setFont(new Font("Segoe UI",Font.BOLD,14));p.add(label,BorderLayout.NORTH);list.setBackground(UiTheme.WHITE);list.setForeground(UiTheme.TEXT);list.setSelectionBackground(UiTheme.BLUE);list.setSelectionForeground(UiTheme.WHITE);p.add(new JScrollPane(list),BorderLayout.CENTER);return p;}
    private void loadCourses(){run("Loading courses",provider::getCourses,list->{course.removeAllItems();list.forEach(course::addItem);if(list.isEmpty())message.setText("No courses found.");});}
    private void loadRoster(){CourseOption c=(CourseOption)course.getSelectedItem();if(c==null){availableModel.clear();enrolledModel.clear();return;}run("Loading roster",()->provider.getRoster(c.id()),roster->{availableModel.clear();enrolledModel.clear();roster.available().forEach(availableModel::addElement);roster.enrolled().forEach(enrolledModel::addElement);message.setText(roster.enrolled().size()+" students enrolled.");});}
    private void enroll(){CourseOption c=(CourseOption)course.getSelectedItem();StudentOption s=available.getSelectedValue();if(c==null||s==null){message.setText("Select a course and an available student.");return;}run("Enrolling student",()->{provider.enroll(s.id(),c.id());return null;},v->{message.setText("Student enrolled.");loadRoster();});}
    private void unenroll(){CourseOption c=(CourseOption)course.getSelectedItem();StudentOption s=enrolled.getSelectedValue();if(c==null||s==null){message.setText("Select an enrolled student.");return;}if(JOptionPane.showConfirmDialog(this,"Remove "+s.name()+" from this course?","Remove enrollment",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;run("Removing enrollment",()->{provider.remove(s.id(),c.id());return null;},v->{message.setText("Enrollment removed.");loadRoster();});}
    private <T>void run(String title,Work<T>w,Done<T>d){setEnabled(false);new SwingWorker<T,Void>(){@Override protected T doInBackground()throws Exception{return w.run();}@Override protected void done(){setEnabled(true);try{d.accept(get());}catch(InterruptedException e){Thread.currentThread().interrupt();error(title+" was interrupted.");}catch(ExecutionException e){error(e.getCause()==null?title+" failed.":e.getCause().getMessage());}}}.execute();}
    private void error(String text){if(ProtectedSession.closeIfExpired(this,text,"Enrollments"))return;message.setForeground(new Color(0xB42318));message.setText(text);JOptionPane.showMessageDialog(this,text,"Enrollments",JOptionPane.ERROR_MESSAGE);}
    private static JButton button(String text,Color bg,Color fg){JButton b=new JButton(text);b.setFont(new Font("Segoe UI",Font.BOLD,12));UiTheme.styleButton(b,bg,fg);return b;}
    @FunctionalInterface private interface Work<T>{T run()throws Exception;}@FunctionalInterface private interface Done<T>{void accept(T t);}
    record CourseOption(long id,String code,String name){@Override public String toString(){return code+" — "+name;}}
    record StudentOption(long id,String name,String email){@Override public String toString(){return name+" ("+email+")";}}
    record Roster(List<StudentOption> available,List<StudentOption> enrolled){}
    interface EnrollmentProvider{List<CourseOption>getCourses()throws Exception;Roster getRoster(long courseId)throws Exception;void enroll(long studentId,long courseId)throws Exception;void remove(long studentId,long courseId)throws Exception;}
    static final class SQLiteEnrollmentProvider implements EnrollmentProvider{
        private final AdminAuthenticator auth;private final AuthenticatedUser user;private final CourseDAO courses;private final StudentDAO students;private final StudentCourseDAO enrollments;
        SQLiteEnrollmentProvider(AdminAuthenticator a,AuthenticatedUser u,CourseDAO c,StudentDAO s,StudentCourseDAO e){StudentsFrame.requireAdminSession(a,u);auth=a;user=u;courses=c;students=s;enrollments=e;}
        @Override public List<CourseOption>getCourses()throws SQLException{return ProtectedSession.execute(auth,user,()->courses.getAllCourses().stream().map(c->new CourseOption(c.getCourseId(),c.getCourseCode(),c.getCourseName())).toList());}
        @Override public Roster getRoster(long id)throws SQLException{return ProtectedSession.execute(auth,user,()->{if(courses.getCourseById(id)==null)throw new SQLException("Course not found.");List<Student>all=students.getAllStudents(),joined=enrollments.getStudentsInCourse(id);java.util.Set<Long>ids=joined.stream().map(Student::getStudentId).collect(java.util.stream.Collectors.toSet());return new Roster(all.stream().filter(s->!ids.contains(s.getStudentId())).map(SQLiteEnrollmentProvider::option).toList(),joined.stream().map(SQLiteEnrollmentProvider::option).toList());});}
        @Override public void enroll(long sid,long cid)throws SQLException{ProtectedSession.execute(auth,user,()->{enrollments.enrollStudent(sid,cid);return null;});}
        @Override public void remove(long sid,long cid)throws SQLException{ProtectedSession.execute(auth,user,()->{enrollments.removeStudentFromCourse(sid,cid);return null;});}
        private static StudentOption option(Student s){return new StudentOption(s.getStudentId(),s.getName(),s.getEmail());}
    }
}
