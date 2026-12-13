package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import database.CourseDAO;
import database.ReportDAO;
import database.ReportDAO.ReportData;
import database.ReportDAO.StudentReport;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import models.Course;

/** Admin-only reports for absences across CLOSED sessions. */
@SuppressWarnings("serial")
public final class ReportsFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    private final ReportProvider provider;
    private final JComboBox<CourseOption> courseChoice = new JComboBox<>();
    private final JTextField startDateField = new JTextField(LocalDate.now().withDayOfMonth(1).toString(), 12);
    private final JTextField endDateField = new JTextField(LocalDate.now().toString(), 12);
    private final JButton generateButton = button("Generate Report", UiTheme.BLUE, UiTheme.WHITE);
    private final JLabel messageLabel = new JLabel("Choose a course and date range to generate a report.");
    private final DefaultTableModel tableModel = new DefaultTableModel(new Object[] {
            "Student ID", "Student Name", "Total Sessions", "Present Count", "Absent Count",
            "Missing Records", "Absence Percentage" }, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(tableModel);

    public ReportsFrame(AdminAuthenticator authenticator, AuthenticatedUser user) {
        this(authenticator, user, new SQLiteReportProvider(authenticator, user, new CourseDAO(), new ReportDAO()));
    }

    ReportsFrame(AdminAuthenticator authenticator, AuthenticatedUser user, ReportProvider provider) {
        super("Attendance Reports");
        requireAdminSession(authenticator, user);
        this.provider = java.util.Objects.requireNonNull(provider);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1000, 650));
        setSize(1250, 780);
        setLocationRelativeTo(null);
        getContentPane().setBackground(UiTheme.BACKGROUND);
        setLayout(new BorderLayout());
        add(buildHeader(), BorderLayout.NORTH);
        add(buildBody(), BorderLayout.CENTER);
        table.setRowHeight(30);
        table.setFillsViewportHeight(true);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        UiTheme.styleTable(table);
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        table.getColumnModel().getColumn(6).setCellRenderer(new PercentageRenderer());
        generateButton.addActionListener(event -> generateReport());
        setBusy(true);
        new SwingWorker<List<CourseOption>, Void>() {
            @Override protected List<CourseOption> doInBackground() throws Exception { return provider.getCourses(); }
            @Override protected void done() {
                try {
                    for (CourseOption course : get()) courseChoice.addItem(course);
                    if (courseChoice.getItemCount() == 0) setMessage("No courses found.", UiTheme.SECONDARY_TEXT);
                    else setMessage("Choose a course and date range to generate a report.", UiTheme.SECONDARY_TEXT);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt(); setMessage("Course loading was interrupted.", UiTheme.DANGER);
                } catch (ExecutionException e) { showError("Could not load courses", e.getCause()); }
                finally { setBusy(false); }
            }
        }.execute();
    }

    static void requireAdminSession(AdminAuthenticator authenticator, AuthenticatedUser user) {
        ProtectedSession.requireActive(authenticator, user);
        if (user.role() != Role.ADMIN)
            throw new SecurityException("Reports are available to authenticated Admin users only.");
    }

    static boolean isAuthorizedForReports(AdminAuthenticator authenticator, AuthenticatedUser user) {
        try { requireAdminSession(authenticator, user); return true; }
        catch (SecurityException e) { return false; }
    }

    static boolean isAboveAbsenceThreshold(double percentage) { return percentage > 25.0; }
    static Color absencePercentageColor(double percentage) { return isAboveAbsenceThreshold(percentage) ? UiTheme.DANGER : UiTheme.TEXT; }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(UiTheme.NAVY);
        header.setBorder(BorderFactory.createEmptyBorder(23, 30, 23, 30));
        JPanel titles = new JPanel(); titles.setOpaque(false); titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel eyebrow = new JLabel("UNIVERSITY ADMINISTRATION  /  ANALYTICS");
        eyebrow.setForeground(UiTheme.TURQUOISE); eyebrow.setFont(new Font("Segoe UI", Font.BOLD, 11));
        JLabel title = new JLabel("Attendance Reports");
        title.setForeground(UiTheme.WHITE); title.setFont(new Font("Segoe UI", Font.BOLD, 27));
        JLabel subtitle = new JLabel("Review absence rates across closed course sessions");
        subtitle.setForeground(UiTheme.WHITE); subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        titles.add(eyebrow); titles.add(Box.createVerticalStrut(5)); titles.add(title); titles.add(subtitle);
        header.add(titles, BorderLayout.CENTER);
        return header;
    }

    private JPanel buildBody() {
        JPanel body = new JPanel(new BorderLayout(0, 16)); body.setBackground(UiTheme.BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(22, 26, 26, 26));
        JPanel filters = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 12, 13));
        filters.setBackground(UiTheme.WHITE); filters.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER));
        filters.add(label("Course")); courseChoice.setPreferredSize(new Dimension(250, 34)); filters.add(courseChoice);
        UiTheme.styleComboBox(courseChoice); courseChoice.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER));
        filters.add(label("Start date (YYYY-MM-DD)")); startDateField.setPreferredSize(new Dimension(125, 34)); filters.add(startDateField);
        filters.add(label("End date (YYYY-MM-DD)")); endDateField.setPreferredSize(new Dimension(125, 34)); filters.add(endDateField);
        UiTheme.styleTextComponent(startDateField);
        UiTheme.styleTextComponent(endDateField);
        startDateField.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.BORDER), BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        endDateField.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.BORDER), BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        filters.add(generateButton);
        JPanel center = new JPanel(new BorderLayout(0, 9)); center.setOpaque(false);
        messageLabel.setForeground(UiTheme.SECONDARY_TEXT); messageLabel.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        center.add(messageLabel, BorderLayout.NORTH);
        JPanel tableCard = new JPanel(new BorderLayout()); tableCard.setBackground(UiTheme.WHITE);
        tableCard.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER)); tableCard.add(new JScrollPane(table), BorderLayout.CENTER);
        center.add(tableCard, BorderLayout.CENTER);
        body.add(filters, BorderLayout.NORTH); body.add(center, BorderLayout.CENTER);
        return body;
    }

    private void generateReport() {
        CourseOption course = (CourseOption) courseChoice.getSelectedItem();
        if (course == null) { setMessage("Select a course first.", UiTheme.DANGER); return; }
        final LocalDate startDate, endDate;
        try { startDate = LocalDate.parse(startDateField.getText().trim()); endDate = LocalDate.parse(endDateField.getText().trim()); }
        catch (DateTimeParseException e) { setMessage("Enter valid dates in YYYY-MM-DD format.", UiTheme.DANGER); return; }
        if (endDate.isBefore(startDate)) { setMessage("End date must be on or after the start date.", UiTheme.DANGER); return; }
        setBusy(true); setMessage("Generating report...", UiTheme.SECONDARY_TEXT);
        new SwingWorker<ReportData, Void>() {
            @Override protected ReportData doInBackground() throws Exception {
                return provider.generate(course.courseId(), startDate, endDate);
            }
            @Override protected void done() {
                try { displayReport(get()); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); setMessage("Report generation was interrupted.", UiTheme.DANGER); }
                catch (ExecutionException e) { showError("Could not generate report", e.getCause()); }
                finally { setBusy(false); }
            }
        }.execute();
    }

    private void displayReport(ReportData report) {
        tableModel.setRowCount(0);
        for (StudentReport student : report.students()) {
            tableModel.addRow(new Object[] { student.studentId(), student.studentName(), student.totalSessions(),
                    student.presentCount(), student.absentCount(), student.missingRecords(), student.absencePercentage() });
        }
        if (report.closedSessionCount() == 0 && report.students().isEmpty()) {
            setMessage("No CLOSED sessions or enrolled students were found for this course and date range.", UiTheme.SECONDARY_TEXT);
        } else if (report.closedSessionCount() == 0) {
            setMessage("No CLOSED sessions in this date range. Enrolled students are listed; no absence rate can be measured.", UiTheme.SECONDARY_TEXT);
        } else if (report.students().isEmpty()) {
            setMessage("Closed sessions were found, but no students are enrolled in this course.", UiTheme.SECONDARY_TEXT);
        } else {
            long missing = report.students().stream().mapToLong(StudentReport::missingRecords).sum();
            setMessage("Closed sessions: " + report.closedSessionCount() + " | Students: " + report.students().size()
                    + " | Missing attendance records: " + missing + " (not counted as present or absent).", UiTheme.SECONDARY_TEXT);
        }
    }

    private void setBusy(boolean busy) { generateButton.setEnabled(!busy); courseChoice.setEnabled(!busy); }
    private void setMessage(String text, Color color) { messageLabel.setText(text); messageLabel.setForeground(color); }
    private void showError(String title, Throwable error) {
        String message = error == null ? "Unknown error" : error.getMessage();
        if (ProtectedSession.closeIfExpired(this, message, title)) return;
        setMessage(title + ": " + (message == null ? "database operation failed" : message), UiTheme.DANGER);
        JOptionPane.showMessageDialog(this, message, title, JOptionPane.ERROR_MESSAGE);
    }
    private static JLabel label(String text) { JLabel label = new JLabel(text); label.setForeground(UiTheme.TEXT); label.setFont(new Font("Segoe UI", Font.BOLD, 12)); return label; }
    private static JButton button(String text, Color background, Color foreground) {
        JButton button = new JButton(text); button.setBackground(background); button.setForeground(foreground);
        button.setFont(new Font("Segoe UI", Font.BOLD, 12)); button.setBorder(BorderFactory.createEmptyBorder(10, 15, 10, 15));
        button.setFocusPainted(false); UiTheme.styleButton(button, background, foreground); return button;
    }

    private static final class PercentageRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                boolean focus, int row, int column) {
            Component component = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            double percentage = value instanceof Number number ? number.doubleValue() : 0.0;
            setText(String.format(java.util.Locale.ROOT, "%.1f%%", percentage));
            component.setForeground(selected ? table.getSelectionForeground() : absencePercentageColor(percentage));
            component.setBackground(selected ? table.getSelectionBackground() : table.getBackground());
            setHorizontalAlignment(SwingConstants.CENTER);
            return component;
        }
    }

    record CourseOption(long courseId, String courseCode, String courseName) {
        @Override public String toString() { return courseCode + " - " + courseName; }
    }

    interface ReportProvider {
        List<CourseOption> getCourses() throws Exception;
        ReportData generate(long courseId, LocalDate startDate, LocalDate endDate) throws Exception;
    }

    static final class SQLiteReportProvider implements ReportProvider {
        private final AdminAuthenticator authenticator;
        private final AuthenticatedUser user;
        private final CourseDAO courseDAO;
        private final ReportDAO reportDAO;
        SQLiteReportProvider(AdminAuthenticator authenticator, AuthenticatedUser user,
                CourseDAO courseDAO, ReportDAO reportDAO) {
            requireAdminSession(authenticator, user);
            this.authenticator = authenticator;
            this.user = user;
            this.courseDAO = courseDAO;
            this.reportDAO = reportDAO;
        }
        @Override public List<CourseOption> getCourses() throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> courseDAO.getAllCourses().stream()
                    .map(course -> new CourseOption(course.getCourseId(), course.getCourseCode(), course.getCourseName()))
                    .toList());
        }
        @Override public ReportData generate(long courseId, LocalDate startDate, LocalDate endDate) throws SQLException {
            return ProtectedSession.execute(authenticator, user,
                    () -> reportDAO.generateCourseReport(courseId, startDate, endDate));
        }
    }
}
