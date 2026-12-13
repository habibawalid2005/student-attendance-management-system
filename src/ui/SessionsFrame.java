package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import database.CourseDAO;
import database.SessionDAO;
import database.TeacherDAO;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import models.Course;
import models.Session;
import models.Teacher;

/** Session scheduling and status management without QR functionality. */
@SuppressWarnings("serial")
public final class SessionsFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    private final SessionProvider provider;
    private final JComboBox<CourseOption> course = new JComboBox<>();
    private final JComboBox<TeacherOption> teacher = new JComboBox<>();
    private final JTextField date = new JTextField("2026-12-20", 10);
    private final JTextField start = new JTextField("09:00", 6);
    private final JTextField end = new JTextField("10:00", 6);
    private final JComboBox<String> status = new JComboBox<>(new String[] {"OPEN", "CLOSED"});
    private final DefaultTableModel model = new DefaultTableModel(new Object[] {"ID","Course","Teacher","Date","Start","End","Status"},0) {
        @Override public boolean isCellEditable(int r,int c){return false;}
    };
    private final JTable table = new JTable(model);
    private final JButton create = button("Create Session",UiTheme.BLUE,UiTheme.WHITE);
    private final JButton save = button("Save Changes",UiTheme.DARK_BLUE,UiTheme.WHITE);
    private final JButton delete = button("Delete",new Color(0xB42318),UiTheme.WHITE);
    private final JButton closeOwn = button("Close My Session",UiTheme.TURQUOISE,UiTheme.WHITE);
    private final JButton reload = button("Reload",UiTheme.WHITE,UiTheme.NAVY);
    private final JLabel message = new JLabel("Create and manage class sessions.");

    public SessionsFrame(AdminAuthenticator auth,AuthenticatedUser user){this(auth,user,new SQLiteSessionProvider(auth,user,new SessionDAO(),new CourseDAO(),new TeacherDAO()));}
    SessionsFrame(AdminAuthenticator auth,AuthenticatedUser user,SessionProvider provider){
        super("Class Sessions"); requireAccess(auth,user); this.provider=provider;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);setMinimumSize(new Dimension(980,620));setSize(1160,740);setLocationRelativeTo(null);
        getContentPane().setBackground(UiTheme.BACKGROUND);setLayout(new BorderLayout());
        JPanel header=new JPanel(new BorderLayout());header.setBackground(UiTheme.NAVY);header.setBorder(BorderFactory.createEmptyBorder(20,26,20,26));
        JLabel title=new JLabel("Class Sessions");title.setForeground(UiTheme.WHITE);title.setFont(new Font("Segoe UI",Font.BOLD,25));header.add(title,BorderLayout.WEST);add(header,BorderLayout.NORTH);
        JPanel body=new JPanel(new BorderLayout(0,12));body.setBackground(UiTheme.BACKGROUND);body.setBorder(BorderFactory.createEmptyBorder(18,22,22,22));
        JPanel form=new JPanel(new java.awt.GridBagLayout());form.setBackground(UiTheme.WHITE);form.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.BORDER),BorderFactory.createEmptyBorder(12,14,12,14)));
        addField(form,"Course",course,0,0);addField(form,"Teacher",teacher,1,0);addField(form,"Date (YYYY-MM-DD)",date,2,0);addField(form,"Start (HH:MM)",start,3,0);addField(form,"End (HH:MM)",end,4,0);addField(form,"Status",status,5,0);
        for(JComboBox<?> c:List.of(course,teacher,status))UiTheme.styleComboBox(c);UiTheme.styleTextComponent(date);UiTheme.styleTextComponent(start);UiTheme.styleTextComponent(end);
        JPanel actions=new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT,8,2));actions.setOpaque(false);actions.add(create);actions.add(save);actions.add(delete);actions.add(closeOwn);actions.add(reload);form.add(actions,new java.awt.GridBagConstraints(6,0,1,2,1,0,java.awt.GridBagConstraints.WEST,java.awt.GridBagConstraints.HORIZONTAL,new java.awt.Insets(4,6,4,6),0,0));
        body.add(form,BorderLayout.NORTH);table.setRowHeight(29);UiTheme.styleTable(table);JScrollPane scroll=new JScrollPane(table);scroll.getViewport().setBackground(UiTheme.WHITE);body.add(scroll,BorderLayout.CENTER);
        message.setForeground(UiTheme.SECONDARY_TEXT);message.setBorder(BorderFactory.createEmptyBorder(6,2,0,2));body.add(message,BorderLayout.SOUTH);add(body,BorderLayout.CENTER);
        table.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())loadSelected();});course.addActionListener(e->loadTeachers());
        create.addActionListener(e->createSession());save.addActionListener(e->saveSession());delete.addActionListener(e->deleteSession());closeOwn.addActionListener(e->closeSelected());reload.addActionListener(e->loadInitial());
        setRoleControls();loadInitial();
    }
    static boolean isAuthorizedForSessions(AdminAuthenticator auth,AuthenticatedUser user){try{requireAccess(auth,user);return true;}catch(SecurityException e){return false;}}
    private static void requireAccess(AdminAuthenticator auth,AuthenticatedUser user){ProtectedSession.requireActive(auth,user);if(user.role()!=Role.ADMIN&&user.role()!=Role.TEACHER)throw new SecurityException("Staff access required.");if(user.role()==Role.TEACHER&&(user.teacherId()==null||user.teacherId()<=0))throw new SecurityException("A valid teacher identity is required.");}
    private static void addField(JPanel p,String name,java.awt.Component component,int x,int y){java.awt.GridBagConstraints c=new java.awt.GridBagConstraints();c.gridx=x;c.gridy=y;c.fill=java.awt.GridBagConstraints.HORIZONTAL;c.insets=new java.awt.Insets(4,6,4,6);c.weightx=1;p.add(new JLabel(name),c);c.gridy=y+1;p.add(component,c);}
    private void setRoleControls(){boolean admin=provider.isAdmin();create.setVisible(admin);save.setVisible(admin);delete.setVisible(admin);teacher.setEnabled(admin);course.setEnabled(admin);status.setEnabled(admin);closeOwn.setVisible(!admin);}
    private void loadInitial(){run("Loading sessions",()->new InitialData(provider.getInitial(),provider.getCourses()),data->{model.setRowCount(0);course.removeAllItems();data.rows().forEach(r->model.addRow(new Object[]{r.id(),r.course(),r.teacher(),r.date(),r.start(),r.end(),r.status()}));data.courses().forEach(course::addItem);if(!provider.isAdmin()){teacher.setVisible(false);date.setEnabled(false);start.setEnabled(false);end.setEnabled(false);}if(data.rows().isEmpty())message.setText("No sessions are scheduled.");});}
    private void loadTeachers(){CourseOption selected=(CourseOption)course.getSelectedItem();teacher.removeAllItems();if(selected==null)return;run("Loading teachers",()->provider.getTeachers(selected.id()),list->list.forEach(teacher::addItem));}
    private void loadSelected(){int row=table.getSelectedRow();if(row<0)return;long id=((Number)model.getValueAt(table.convertRowIndexToModel(row),0)).longValue();run("Loading session",()->provider.getDetails(id),s->{selectCourse(s.courseId());selectTeacher(s.teacherId());date.setText(s.date());start.setText(s.start());end.setText(s.end());status.setSelectedItem(s.status());});}
    private void selectCourse(long id){for(int i=0;i<course.getItemCount();i++)if(course.getItemAt(i).id()==id){course.setSelectedIndex(i);break;}}
    private void selectTeacher(long id){for(int i=0;i<teacher.getItemCount();i++)if(teacher.getItemAt(i).id()==id){teacher.setSelectedIndex(i);break;}}
    private Session input(long id){CourseOption c=(CourseOption)course.getSelectedItem();TeacherOption t=(TeacherOption)teacher.getSelectedItem();if(c==null||t==null)throw new IllegalArgumentException("Select a course and assigned teacher.");return new Session(id,c.id(),t.id(),date.getText().trim(),start.getText().trim(),end.getText().trim(),String.valueOf(status.getSelectedItem()));}
    private void createSession(){try{run("Creating session",()->{provider.create(input(0));return "Session created.";},m->{message.setText(m);reloadTable();});}catch(RuntimeException e){error(e.getMessage());}}
    private void saveSession(){long id=selectedId();if(id<=0)return;try{run("Saving session",()->{provider.update(id,input(id));return "Session updated.";},m->{message.setText(m);reloadTable();});}catch(RuntimeException e){error(e.getMessage());}}
    private void deleteSession(){long id=selectedId();if(id<=0)return;if(JOptionPane.showConfirmDialog(this,"Delete the selected session? Sessions with attendance records cannot be deleted.","Delete session",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;run("Deleting session",()->{provider.delete(id);return "Session deleted.";},m->{message.setText(m);reloadTable();});}
    private void closeSelected(){long id=selectedId();if(id<=0)return;run("Closing session",()->{provider.close(id);return "Session closed. Attendance is now read-only.";},m->{message.setText(m);reloadTable();});}
    private long selectedId(){int row=table.getSelectedRow();return row<0?-1:((Number)model.getValueAt(table.convertRowIndexToModel(row),0)).longValue();}
    private void reloadTable(){model.setRowCount(0);loadInitial();}
    private <T>void run(String title,Work<T>w,Done<T>d){setEnabled(false);new SwingWorker<T,Void>(){@Override protected T doInBackground()throws Exception{return w.run();}@Override protected void done(){setEnabled(true);try{d.accept(get());}catch(InterruptedException e){Thread.currentThread().interrupt();error(title+" was interrupted.");}catch(ExecutionException e){Throwable c=e.getCause();error(c==null?title+" failed.":c.getMessage());}}}.execute();}
    private void error(String text){if(ProtectedSession.closeIfExpired(this,text,"Sessions"))return;message.setForeground(new Color(0xB42318));message.setText(text);JOptionPane.showMessageDialog(this,text,"Sessions",JOptionPane.ERROR_MESSAGE);}
    private static JButton button(String s,Color bg,Color fg){JButton b=new JButton(s);b.setFont(new Font("Segoe UI",Font.BOLD,12));UiTheme.styleButton(b,bg,fg);return b;}
    @FunctionalInterface private interface Work<T>{T run()throws Exception;}@FunctionalInterface private interface Done<T>{void accept(T t);}
    record CourseOption(long id,String code,String name){@Override public String toString(){return code+" — "+name;}}
    record TeacherOption(long id,String name){@Override public String toString(){return name;}}
    record SessionRow(long id,String course,String teacher,String date,String start,String end,String status){}
    record SessionDetails(long id,long courseId,long teacherId,String date,String start,String end,String status){}
    record InitialData(List<SessionRow> rows,List<CourseOption> courses){}
    interface SessionProvider{boolean isAdmin();List<CourseOption>getCourses()throws Exception;List<TeacherOption>getTeachers(long courseId)throws Exception;List<SessionRow>getInitial()throws Exception;SessionDetails getDetails(long id)throws Exception;void create(Session s)throws Exception;void update(long id,Session s)throws Exception;void delete(long id)throws Exception;void close(long id)throws Exception;}
    static final class SQLiteSessionProvider implements SessionProvider{
        private final AdminAuthenticator auth;private final AuthenticatedUser user;private final SessionDAO sessions;private final CourseDAO courses;private final TeacherDAO teachers;
        SQLiteSessionProvider(AdminAuthenticator a,AuthenticatedUser u,SessionDAO s,CourseDAO c,TeacherDAO t){requireAccess(a,u);auth=a;user=u;sessions=s;courses=c;teachers=t;}
        @Override public boolean isAdmin(){return user.role()==Role.ADMIN;}
        @Override public List<CourseOption>getCourses()throws SQLException{return ProtectedSession.execute(auth,user,()->(isAdmin()?courses.getAllCourses():courses.getCoursesForTeacher(user.teacherId())).stream().map(c->new CourseOption(c.getCourseId(),c.getCourseCode(),c.getCourseName())).toList());}
        @Override public List<TeacherOption>getTeachers(long cid)throws SQLException{return ProtectedSession.execute(auth,user,()->{requireCourse(cid);return courses.getTeachersForCourse(cid).stream().filter(t->isAdmin()||t.getTeacherId()==user.teacherId()).map(t->new TeacherOption(t.getTeacherId(),t.getName())).toList();});}
        @Override public List<SessionRow>getInitial()throws SQLException{return ProtectedSession.execute(auth,user,()->{List<Session>rows;if(isAdmin())rows=sessions.getAllSessions();else{java.util.Map<Long,Session>visible=new java.util.TreeMap<>();for(Course c:courses.getCoursesForTeacher(user.teacherId()))for(Session s:sessions.getSessionsByCourse(c.getCourseId()))visible.put(s.getSessionId(),s);rows=List.copyOf(visible.values());}return rows.stream().map(s->{try{Course c=courses.getCourseById(s.getCourseId());Teacher t=teachers.getTeacherById(s.getTeacherId());return new SessionRow(s.getSessionId(),c==null?"(missing)":c.getCourseCode()+" — "+c.getCourseName(),t==null?"(missing)":t.getName(),s.getSessionDate(),s.getStartTime(),s.getEndTime(),s.getStatus());}catch(SQLException e){throw new java.util.concurrent.CompletionException(e);}}).toList();});}
        @Override public SessionDetails getDetails(long id)throws SQLException{return ProtectedSession.execute(auth,user,()->{Session s=requireSession(id);return new SessionDetails(s.getSessionId(),s.getCourseId(),s.getTeacherId(),s.getSessionDate(),s.getStartTime(),s.getEndTime(),s.getStatus());});}
        @Override public void create(Session s)throws SQLException{requireAdmin();ProtectedSession.execute(auth,user,()->{courses.getTeachersForCourse(s.getCourseId()).stream().filter(t->t.getTeacherId()==s.getTeacherId()).findFirst().orElseThrow(()->new SecurityException("Assign the selected teacher to this course first."));sessions.createSession(s);return null;});}
        @Override public void update(long id,Session s)throws SQLException{requireAdmin();ProtectedSession.execute(auth,user,()->{s.setSessionId(id);sessions.updateSession(s);return null;});}
        @Override public void delete(long id)throws SQLException{requireAdmin();ProtectedSession.execute(auth,user,()->{sessions.deleteSession(id);return null;});}
        @Override public void close(long id)throws SQLException{if(isAdmin())throw new SecurityException("Only the assigned teacher can close this session.");ProtectedSession.execute(auth,user,()->{Session s=requireSession(id);if(s.getTeacherId()!=user.teacherId())throw new SecurityException("You may close only your own sessions.");sessions.updateSessionStatusForTeacher(id,user.teacherId(),"CLOSED");return null;});}
        private Session requireSession(long id)throws SQLException{Session s=sessions.getSessionById(id);if(s==null)throw new SQLException("Session not found.");requireCourse(s.getCourseId());return s;}
        private void requireCourse(long id)throws SQLException{if(courses.getCourseById(id)==null)throw new SQLException("Course not found.");if(!isAdmin()&&courses.getCoursesForTeacher(user.teacherId()).stream().noneMatch(c->c.getCourseId()==id))throw new SecurityException("This course is not assigned to your Teacher account.");}
        private void requireAdmin(){if(!isAdmin())throw new SecurityException("Only Admin can manage sessions.");}
    }
}
