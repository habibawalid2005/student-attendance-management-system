package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import database.AttendanceDAO;
import database.CourseDAO;
import database.SessionDAO;
import database.StudentCourseDAO;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import models.Attendance;
import models.Course;
import models.Session;
import models.Student;

/** Role-aware manual attendance workspace. */
@SuppressWarnings("serial")
public final class AttendanceFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    private final AttendanceProvider provider;
    private final Long initialCourseId;
    private final JComboBox<CourseOption> courses = new JComboBox<>();
    private final JComboBox<SessionOption> sessions = new JComboBox<>();
    private final JButton reload = button("Reload", UiTheme.WHITE, UiTheme.NAVY);
    private final JButton save = button("Save Attendance", UiTheme.BLUE, UiTheme.WHITE);
    private final JButton close = button("Close Session", new Color(0xB42318), UiTheme.WHITE);
    private final JLabel message = new JLabel("Choose a course and session.");
    private final DefaultTableModel model = new DefaultTableModel(new Object[] {"Student ID", "Student", "Email", "Attendance"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return column == 3 && canEditTable(); }
    };
    private final JTable table = new JTable(model);

    public AttendanceFrame(AdminAuthenticator authenticator, AuthenticatedUser user) {
        this(authenticator, user, null, new SQLiteAttendanceProvider(authenticator, user, new AttendanceDAO(),
                new SessionDAO(), new CourseDAO(), new StudentCourseDAO()));
    }

    AttendanceFrame(AdminAuthenticator authenticator, AuthenticatedUser user, long initialCourseId) {
        this(authenticator, user, initialCourseId, new SQLiteAttendanceProvider(authenticator, user, new AttendanceDAO(),
                new SessionDAO(), new CourseDAO(), new StudentCourseDAO()));
    }

    AttendanceFrame(AdminAuthenticator authenticator, AuthenticatedUser user, Long initialCourseId, AttendanceProvider provider) {
        super("Manual Attendance");
        requireStaff(authenticator, user);
        this.provider = provider;
        this.initialCourseId = initialCourseId;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(900, 600)); setSize(1100, 700); setLocationRelativeTo(null);
        getContentPane().setBackground(UiTheme.BACKGROUND);
        setLayout(new BorderLayout(12, 12));
        JPanel header = new JPanel(new BorderLayout()); header.setBackground(UiTheme.NAVY);
        header.setBorder(BorderFactory.createEmptyBorder(22, 28, 22, 28));
        JLabel title = new JLabel("Manual Attendance"); title.setForeground(UiTheme.WHITE); title.setFont(new Font("Segoe UI", Font.BOLD, 25));
        header.add(title, BorderLayout.WEST); add(header, BorderLayout.NORTH);
        JPanel body = new JPanel(new BorderLayout(0, 12)); body.setBackground(UiTheme.BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(18, 24, 24, 24));
        JPanel controls = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 10, 8)); controls.setBackground(UiTheme.WHITE);
        controls.add(label("Course")); courses.setPreferredSize(new Dimension(250, 34)); UiTheme.styleComboBox(courses); controls.add(courses);
        controls.add(label("Session")); sessions.setPreferredSize(new Dimension(300, 34)); UiTheme.styleComboBox(sessions); controls.add(sessions);
        controls.add(reload); controls.add(save); controls.add(close); body.add(controls, BorderLayout.NORTH);
        JPanel card = new JPanel(new BorderLayout(0, 8)); card.setBackground(UiTheme.WHITE); card.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        table.setRowHeight(30); UiTheme.styleTable(table); table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        table.getColumnModel().getColumn(3).setCellEditor(new DefaultCellEditor(new JComboBox<>(new String[] {"PRESENT", "ABSENT"})));
        JScrollPane scroll = new JScrollPane(table); scroll.getViewport().setBackground(UiTheme.WHITE); card.add(scroll, BorderLayout.CENTER);
        message.setForeground(UiTheme.SECONDARY_TEXT); message.setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2)); card.add(message, BorderLayout.SOUTH);
        body.add(card, BorderLayout.CENTER); add(body, BorderLayout.CENTER);
        courses.addActionListener(e -> loadSessions()); sessions.addActionListener(e -> loadRoster());
        reload.addActionListener(e -> loadCourses()); save.addActionListener(e -> saveAttendance()); close.addActionListener(e -> closeSession());
        loadCourses();
    }

    static void requireStaff(AdminAuthenticator auth, AuthenticatedUser user) {
        ProtectedSession.requireActive(auth, user);
        if (user.role() != Role.ADMIN && user.role() != Role.TEACHER) throw new SecurityException("Staff access required.");
        if (user.role() == Role.TEACHER && (user.teacherId() == null || user.teacherId() <= 0)) throw new SecurityException("A valid teacher identity is required.");
    }
    static boolean isAuthorizedForAttendance(AdminAuthenticator auth, AuthenticatedUser user) {
        try { requireStaff(auth, user); return true; } catch (SecurityException e) { return false; }
    }

    private void loadCourses() { run("Loading courses", () -> provider.getCourses(), result -> {
        courses.removeAllItems(); result.forEach(courses::addItem);
        if (initialCourseId != null) for (int i=0;i<courses.getItemCount();i++) if(courses.getItemAt(i).courseId()==initialCourseId) courses.setSelectedIndex(i);
        if (!result.isEmpty()) loadSessions(); else clearRoster("No courses are assigned.");
    }); }
    private void loadSessions() {
        CourseOption selected = (CourseOption) courses.getSelectedItem(); sessions.removeAllItems(); clearRows();
        if (selected == null) return;
        run("Loading sessions", () -> provider.getSessions(selected.courseId()), result -> {
            result.forEach(sessions::addItem); if (result.isEmpty()) message.setText("No sessions are scheduled for this course."); else loadRoster();
        });
    }
    private void loadRoster() {
        SessionOption selected = (SessionOption) sessions.getSelectedItem(); clearRows();
        if (selected == null) { updateActions(false); return; }
        run("Loading roster", () -> provider.getRoster(selected.sessionId()), roster -> {
            for (StudentRow student : roster.students()) model.addRow(new Object[] {student.studentId(), student.name(), student.email(), student.status() == null ? "PRESENT" : student.status()});
            message.setText("" + roster.courseName() + " | " + selected.status() + " | " + roster.students().size() + " enrolled students");
            updateActions("OPEN".equals(selected.status()));
        });
    }
    private void saveAttendance() {
        SessionOption selected = (SessionOption) sessions.getSelectedItem(); if (selected == null) return;
        if (table.isEditing()) table.getCellEditor().stopCellEditing();
        Map<Long, String> statuses = new LinkedHashMap<>();
        for (int i = 0; i < model.getRowCount(); i++) statuses.put(((Number) model.getValueAt(i, 0)).longValue(), String.valueOf(model.getValueAt(i, 3)));
        run("Saving attendance", () -> provider.save(selected.sessionId(), statuses), result -> { message.setText(result); loadRoster(); });
    }
    private void closeSession() {
        SessionOption selected = (SessionOption) sessions.getSelectedItem(); if (selected == null) return;
        if (JOptionPane.showConfirmDialog(this, "Close this session? Attendance will become read-only for teachers.", "Close session", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        run("Closing session", () -> { provider.close(selected.sessionId()); return "Session closed."; }, result -> { message.setText(result); loadSessions(); });
    }
    private <T> void run(String task, Work<T> work, Done<T> done) {
        setBusy(true);
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return work.run(); }
            @Override protected void done() {
                try { done.accept(get()); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); showError(task + " was interrupted."); }
                catch (ExecutionException e) { showError(userMessage(e.getCause())); }
                finally { setBusy(false); }
            }
        }.execute();
    }
    private void clearRows() { model.setRowCount(0); }
    private boolean canEditTable() { return provider != null && provider.isTeacher() && provider.isSelectedSessionOpen(); }
    private void clearRoster(String text) { clearRows(); message.setText(text); updateActions(false); }
    private void updateActions(boolean open) {
        boolean teacher = provider.isTeacher(); save.setEnabled(teacher && open); close.setEnabled(teacher && open);
    }
    private void setBusy(boolean busy) { reload.setEnabled(!busy); courses.setEnabled(!busy); sessions.setEnabled(!busy); table.setEnabled(!busy); if (busy) { save.setEnabled(false); close.setEnabled(false); } }
    private void showError(String text) { if (ProtectedSession.closeIfExpired(this, text, "Attendance")) return; message.setForeground(new Color(0xB42318)); message.setText(text); JOptionPane.showMessageDialog(this, text, "Attendance", JOptionPane.ERROR_MESSAGE); }
    private static String userMessage(Throwable e) { return e == null || e.getMessage() == null ? "The attendance operation failed." : e.getMessage(); }
    private static JLabel label(String text) { JLabel l = new JLabel(text); l.setForeground(UiTheme.TEXT); l.setFont(new Font("Segoe UI", Font.BOLD, 12)); return l; }
    private static JButton button(String text, Color bg, Color fg) { JButton b = new JButton(text); b.setFont(new Font("Segoe UI", Font.BOLD, 12)); UiTheme.styleButton(b,bg,fg); return b; }

    interface AttendanceProvider {
        boolean isTeacher(); boolean isSelectedSessionOpen();
        List<CourseOption> getCourses() throws Exception; List<SessionOption> getSessions(long courseId) throws Exception;
        Roster getRoster(long sessionId) throws Exception; String save(long sessionId, Map<Long,String> statuses) throws Exception;
        void close(long sessionId) throws Exception;
    }
    record CourseOption(long courseId,String courseCode,String courseName) { @Override public String toString(){return courseCode+" — "+courseName;} }
    record SessionOption(long sessionId,String sessionDate,String startTime,String status) { @Override public String toString(){return "Session "+sessionId+" · "+sessionDate+" · "+startTime+" · "+status;} }
    record StudentRow(long studentId,String name,String email,String status) { }
    record Roster(String courseName,List<StudentRow> students) { }
    @FunctionalInterface private interface Work<T>{T run() throws Exception;}
    @FunctionalInterface private interface Done<T>{void accept(T value);}

    static final class SQLiteAttendanceProvider implements AttendanceProvider {
        private final AdminAuthenticator auth; private final AuthenticatedUser user;
        private final AttendanceDAO attendanceDAO; private final SessionDAO sessionDAO; private final CourseDAO courseDAO; private final StudentCourseDAO enrollmentDAO;
        private volatile boolean selectedOpen;
        SQLiteAttendanceProvider(AdminAuthenticator auth, AuthenticatedUser user, AttendanceDAO attendanceDAO, SessionDAO sessionDAO, CourseDAO courseDAO, StudentCourseDAO enrollmentDAO) {
            requireStaff(auth,user); this.auth=auth; this.user=user; this.attendanceDAO=attendanceDAO; this.sessionDAO=sessionDAO; this.courseDAO=courseDAO; this.enrollmentDAO=enrollmentDAO;
        }
        @Override public boolean isTeacher(){return user.role()==Role.TEACHER;}
        @Override public boolean isSelectedSessionOpen(){return selectedOpen;}
        @Override public List<CourseOption> getCourses() throws SQLException { return ProtectedSession.execute(auth,user,()->(isTeacher()?courseDAO.getCoursesForTeacher(user.teacherId()):courseDAO.getAllCourses()).stream().map(c->new CourseOption(c.getCourseId(),c.getCourseCode(),c.getCourseName())).toList()); }
        @Override public List<SessionOption> getSessions(long courseId) throws SQLException { return ProtectedSession.execute(auth,user,()->{requireCourse(courseId); return sessionDAO.getSessionsByCourse(courseId).stream().map(s->new SessionOption(s.getSessionId(),s.getSessionDate(),s.getStartTime(),s.getStatus())).toList();}); }
        @Override public Roster getRoster(long sessionId) throws SQLException { return ProtectedSession.execute(auth,user,()->{Session s=requireSession(sessionId); List<Student> students=enrollmentDAO.getStudentsInCourse(s.getCourseId()); Map<Long,Attendance> records=new LinkedHashMap<>(); attendanceDAO.getAttendanceBySession(sessionId).forEach(a->records.put(a.getStudentId(),a)); selectedOpen=isTeacher()&&s.getTeacherId()==user.teacherId()&&"OPEN".equals(s.getStatus()); Course c=courseDAO.getCourseById(s.getCourseId()); return new Roster(c.getCourseCode()+" — "+c.getCourseName(),students.stream().map(st->new StudentRow(st.getStudentId(),st.getName(),st.getEmail(),records.containsKey(st.getStudentId())?records.get(st.getStudentId()).getStatus():null)).toList());}); }
        @Override public String save(long sessionId,Map<Long,String> statuses) throws SQLException { return ProtectedSession.execute(auth,user,()->{Session s=requireSession(sessionId); if(!isTeacher()||s.getTeacherId()!=user.teacherId()) throw new SecurityException("Only the teacher assigned to this session can record attendance."); if(!"OPEN".equals(s.getStatus())) throw new IllegalStateException("This session is CLOSED. Attendance is read-only."); AttendanceDAO.ManualBatchResult r=attendanceDAO.saveManualAttendanceBatchForTeacher(sessionId,statuses,user.teacherId()); return "Saved attendance: "+r.inserted()+" new, "+r.updated()+" updated, "+r.unchanged()+" unchanged.";}); }
        @Override public void close(long sessionId) throws SQLException { ProtectedSession.execute(auth,user,()->{if(!isTeacher()) throw new SecurityException("Only teachers can close their sessions."); Session s=requireSession(sessionId); if(s.getTeacherId()!=user.teacherId()) throw new SecurityException("You may close only your own sessions."); sessionDAO.updateSessionStatusForTeacher(sessionId,user.teacherId(),"CLOSED"); return null;}); }
        private Session requireSession(long id)throws SQLException {Session s=sessionDAO.getSessionById(id);if(s==null)throw new SQLException("Session not found.");requireCourse(s.getCourseId());return s;}
        private void requireCourse(long courseId)throws SQLException {if(isTeacher()&&courseDAO.getCoursesForTeacher(user.teacherId()).stream().noneMatch(c->c.getCourseId()==courseId))throw new SecurityException("This course is not assigned to your Teacher account."); if(courseDAO.getCourseById(courseId)==null)throw new SQLException("Course not found.");}
    }
}
