package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import database.DashboardStatsDAO;
import database.DashboardStatsDAO.Statistics;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;

/** Role-aware dashboard shell; unfinished modules display an explicit Coming Soon view. */
@SuppressWarnings("serial")
public final class DashboardFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    private static final Color NAVY = new Color(0x102A43);
    private static final Color BLUE = new Color(0x2563EB);
    private static final Color DARK_BLUE = new Color(0x173B67);
    private static final Color TURQUOISE = new Color(0x18A6A6);
    private static final Color BACKGROUND = new Color(0xF4F7FB);
    private static final Color WHITE = new Color(0xFFFFFF);
    private static final Color TEXT = new Color(0x1E293B);
    private static final Color SECONDARY_TEXT = new Color(0x64748B);
    private static final Color BORDER = new Color(0xE2E8F0);
    private static final String APPLICATION_NAME = "Student Attendance Management System";

    private static final List<String> ADMIN_NAVIGATION = List.of(
            "Dashboard", "Students", "Teachers", "Courses", "Enrollments", "Sessions", "Attendance", "Reports", "Bulk Import");
    private static final List<String> TEACHER_NAVIGATION = List.of(
            "Dashboard", "My Courses", "Sessions", "Attendance");

    private final AdminAuthenticator authenticator;
    private AuthenticatedUser authenticatedUser;
    private final DashboardStatsDAO statsDAO = new DashboardStatsDAO();
    private final JPanel workspace = new JPanel(new BorderLayout());
    private final JPanel contentArea = new JPanel(new BorderLayout());
    private final JPanel navigationButtons = new JPanel();
    private final Map<String, JButton> buttonsByDestination = new LinkedHashMap<>();
    private final Map<String, JLabel> statisticValues = new LinkedHashMap<>();
    private final ModuleWindowRegistry moduleWindows = new ModuleWindowRegistry();
    private JButton logoutButton;
    private JButton refreshButton;
    private String selectedDestination = "Dashboard";
    private int statisticsRefreshGeneration;

    public DashboardFrame(AdminAuthenticator authenticator, AuthenticatedUser authenticatedUser) {
        super(APPLICATION_NAME);
        if (!isValidSession(authenticator, authenticatedUser)) {
            throw new SecurityException("Dashboard access requires a current authenticated session.");
        }
        this.authenticator = authenticator;
        this.authenticatedUser = authenticatedUser;

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1050, 680));
        setSize(1320, 820);
        setLocationRelativeTo(null);
        setContentPane(buildLayout());
        showDashboard();
    }

    /** Role-specific navigation used by both the sidebar and access checks. */
    public static List<String> navigationItemsForRole(Role role) {
        if (role == null) {
            throw new IllegalArgumentException("A verified user role is required.");
        }
        return role == Role.ADMIN ? ADMIN_NAVIGATION : TEACHER_NAVIGATION;
    }

    /** Validates that the principal is an active result issued by this authenticator. */
    public static boolean isValidSession(AdminAuthenticator authenticator, AuthenticatedUser user) {
        return authenticator != null && user != null && authenticator.isAuthenticated(user);
    }

    /** Message used for modules whose screens have not been implemented. */
    public static String comingSoonMessage(String destination) {
        return destination + " — Coming Soon";
    }

    /** Reads fresh database values through the same DAO path used by the overview. */
    static Statistics readDashboardStatistics(DashboardStatsDAO statsDAO) throws SQLException {
        return statsDAO.getStatistics();
    }

    /** Invalidates the active principal before invoking the return-to-login action. */
    static void clearSessionAndReturnToLogin(
            AdminAuthenticator authenticator, AuthenticatedUser user, Runnable returnToLogin) {
        if (authenticator != null) {
            authenticator.clearSession(user);
        }
        returnToLogin.run();
    }

    static void clearSessionDisposeWindowsAndReturnToLogin(AdminAuthenticator authenticator,
            AuthenticatedUser user, ModuleWindowRegistry windows, Runnable returnToLogin) {
        if (authenticator != null) authenticator.clearSession(user);
        if (windows != null) windows.disposeAll();
        returnToLogin.run();
    }

    private JPanel buildLayout() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BACKGROUND);
        root.add(buildSidebar(), BorderLayout.WEST);

        workspace.setBackground(BACKGROUND);
        workspace.add(buildTopBar(), BorderLayout.NORTH);
        contentArea.setBackground(BACKGROUND);
        workspace.add(contentArea, BorderLayout.CENTER);
        root.add(workspace, BorderLayout.CENTER);
        return root;
    }

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setBackground(NAVY);
        sidebar.setPreferredSize(new Dimension(248, 0));

        JPanel brand = new JPanel();
        brand.setBackground(NAVY);
        brand.setBorder(BorderFactory.createEmptyBorder(26, 22, 24, 18));
        brand.setLayout(new BoxLayout(brand, BoxLayout.Y_AXIS));
        JLabel acronym = new JLabel("SAMS");
        acronym.setForeground(TURQUOISE);
        acronym.setFont(new Font("Segoe UI", Font.BOLD, 13));
        JLabel brandTitle = new JLabel("Attendance Portal");
        brandTitle.setForeground(WHITE);
        brandTitle.setFont(new Font("Segoe UI", Font.BOLD, 17));
        brandTitle.setBorder(BorderFactory.createEmptyBorder(7, 0, 0, 0));
        brand.add(acronym);
        brand.add(brandTitle);
        sidebar.add(brand, BorderLayout.NORTH);

        navigationButtons.setBackground(NAVY);
        navigationButtons.setBorder(BorderFactory.createEmptyBorder(4, 12, 10, 12));
        navigationButtons.setLayout(new BoxLayout(navigationButtons, BoxLayout.Y_AXIS));
        for (String destination : navigationItemsForRole(authenticatedUser.role())) {
            JButton button = createNavigationButton(destination);
            buttonsByDestination.put(destination, button);
            navigationButtons.add(button);
            navigationButtons.add(Box.createVerticalStrut(5));
        }
        sidebar.add(navigationButtons, BorderLayout.CENTER);
        refreshNavigationSelection();

        JLabel roleHint = new JLabel(authenticatedUser.role().name() + " WORKSPACE");
        roleHint.setForeground(TURQUOISE);
        roleHint.setFont(new Font("Segoe UI", Font.BOLD, 10));
        roleHint.setBorder(BorderFactory.createEmptyBorder(16, 22, 20, 22));
        sidebar.add(roleHint, BorderLayout.SOUTH);
        return sidebar;
    }

    private JButton createNavigationButton(String destination) {
        JButton button = new JButton(destination);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        button.setForeground(WHITE);
        button.setBackground(NAVY);
        button.setBorder(BorderFactory.createEmptyBorder(11, 13, 11, 10));
        button.setFocusPainted(false);
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        UiTheme.styleButton(button, NAVY, WHITE);
        button.addActionListener(event -> navigateTo(destination));
        return button;
    }

    private JPanel buildTopBar() {
        JPanel topBar = new JPanel(new BorderLayout(20, 0));
        topBar.setBackground(WHITE);
        topBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
                BorderFactory.createEmptyBorder(18, 28, 18, 26)));

        JLabel appName = new JLabel(APPLICATION_NAME);
        appName.setForeground(NAVY);
        appName.setFont(new Font("Segoe UI", Font.BOLD, 19));
        topBar.add(appName, BorderLayout.CENTER);

        JPanel account = new JPanel();
        account.setOpaque(false);
        account.setLayout(new BoxLayout(account, BoxLayout.X_AXIS));
        JPanel identity = new JPanel();
        identity.setOpaque(false);
        identity.setLayout(new BoxLayout(identity, BoxLayout.Y_AXIS));
        JLabel username = new JLabel(authenticatedUser.username());
        username.setForeground(TEXT);
        username.setFont(new Font("Segoe UI", Font.BOLD, 13));
        JLabel role = new JLabel(authenticatedUser.role().name());
        role.setForeground(SECONDARY_TEXT);
        role.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        identity.add(username);
        identity.add(Box.createVerticalStrut(3));
        identity.add(role);

        refreshButton = new JButton("Refresh");
        refreshButton.setFont(new Font("Segoe UI", Font.BOLD, 12));
        refreshButton.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        UiTheme.styleButton(refreshButton, WHITE, NAVY);
        refreshButton.setToolTipText("Refresh dashboard totals from the database");
        refreshButton.addActionListener(event -> refreshDashboard());

        logoutButton = new JButton("Logout");
        logoutButton.setForeground(WHITE);
        logoutButton.setBackground(DARK_BLUE);
        logoutButton.setFont(new Font("Segoe UI", Font.BOLD, 12));
        logoutButton.setBorder(BorderFactory.createEmptyBorder(10, 17, 10, 17));
        logoutButton.setFocusPainted(false);
        logoutButton.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        UiTheme.styleButton(logoutButton, DARK_BLUE, WHITE);
        logoutButton.addActionListener(event -> logout());

        account.add(identity);
        account.add(Box.createHorizontalStrut(20));
        account.add(refreshButton);
        account.add(Box.createHorizontalStrut(9));
        account.add(logoutButton);
        topBar.add(account, BorderLayout.EAST);
        return topBar;
    }

    private void navigateTo(String destination) {
        if (!isValidSession(authenticator, authenticatedUser)) {
            expireDashboardSession();
            return;
        }
        if (!navigationItemsForRole(authenticatedUser.role()).contains(destination)) {
            return;
        }
        selectedDestination = destination;
        refreshNavigationSelection();
        if ("Dashboard".equals(destination)) {
            showDashboard();
        } else if ("Sessions".equals(destination)) {
            openModuleWindow(new SessionsFrame(authenticator, authenticatedUser));
        } else if ("Attendance".equals(destination)) {
            openModuleWindow(new AttendanceFrame(authenticator, authenticatedUser));
        } else if (opensStudentsManagement(authenticatedUser.role(), destination)) {
            openModuleWindow(new StudentsFrame(authenticator, authenticatedUser));
        } else if ("Teachers".equals(destination) && authenticatedUser.role() == Role.ADMIN) {
            openModuleWindow(new TeachersFrame(authenticator, authenticatedUser));
        } else if ("Courses".equals(destination) && authenticatedUser.role() == Role.ADMIN) {
            openModuleWindow(new CoursesFrame(authenticator, authenticatedUser));
        } else if ("Reports".equals(destination) && authenticatedUser.role() == Role.ADMIN) {
            openModuleWindow(new ReportsFrame(authenticator, authenticatedUser));
        } else if ("Enrollments".equals(destination) && authenticatedUser.role() == Role.ADMIN) {
            openModuleWindow(new EnrollmentsFrame(authenticator, authenticatedUser));
        } else if (opensBulkImport(authenticatedUser.role(), destination)) {
            openModuleWindow(new BulkImportFrame(authenticator, authenticatedUser));
        } else if ("My Courses".equals(destination) && authenticatedUser.role() == Role.TEACHER) {
            openModuleWindow(new MyCoursesFrame(authenticator, authenticatedUser,
                    courseId -> openModuleWindow(new AttendanceFrame(authenticator, authenticatedUser, courseId))));
        } else {
            showComingSoon(destination);
        }
    }

    /** Shared navigation predicate, kept testable so the visible Admin entry cannot become an inert link. */
    static boolean opensStudentsManagement(Role role, String destination) {
        return role == Role.ADMIN && "Students".equals(destination);
    }

    static boolean opensBulkImport(Role role, String destination) {
        return role == Role.ADMIN && "Bulk Import".equals(destination);
    }

    private void showDashboard() {
        contentArea.removeAll();
        contentArea.add(buildOverview(), BorderLayout.CENTER);
        contentArea.revalidate();
        contentArea.repaint();
        refreshStatistics();
    }

    private JPanel buildOverview() {
        JPanel overview = new JPanel(new BorderLayout(0, 20));
        overview.setBackground(BACKGROUND);
        overview.setBorder(BorderFactory.createEmptyBorder(27, 30, 30, 30));

        JPanel intro = new JPanel();
        intro.setOpaque(false);
        intro.setLayout(new BoxLayout(intro, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Dashboard overview");
        title.setForeground(TEXT);
        title.setFont(new Font("Segoe UI", Font.BOLD, 24));
        JLabel subtitle = new JLabel("Current totals from the local attendance database");
        subtitle.setForeground(SECONDARY_TEXT);
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        subtitle.setBorder(BorderFactory.createEmptyBorder(5, 0, 0, 0));
        intro.add(title);
        intro.add(subtitle);
        overview.add(intro, BorderLayout.NORTH);

        JPanel cards = new JPanel(new GridLayout(2, 2, 16, 16));
        cards.setOpaque(false);
        cards.add(statisticCard("Total Students", "totalStudents"));
        cards.add(statisticCard("Total Teachers", "totalTeachers"));
        cards.add(statisticCard("Total Courses", "totalCourses"));
        cards.add(statisticCard("Total Sessions", "totalSessions"));
        overview.add(cards, BorderLayout.CENTER);
        return overview;
    }

    private JPanel statisticCard(String title, String key) {
        JPanel card = new JPanel(new BorderLayout(0, 12));
        card.setBackground(WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(22, 23, 20, 23)));
        JLabel label = new JLabel(title.toUpperCase());
        label.setForeground(SECONDARY_TEXT);
        label.setFont(new Font("Segoe UI", Font.BOLD, 11));
        JLabel value = new JLabel("Loading…");
        value.setForeground(TEXT);
        value.setFont(new Font("Segoe UI", Font.BOLD, 31));
        statisticValues.put(key, value);
        card.add(label, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        JPanel accent = new JPanel();
        accent.setBackground(key.equals("totalSessions") ? TURQUOISE : BLUE);
        accent.setPreferredSize(new Dimension(4, 4));
        card.add(accent, BorderLayout.WEST);
        return card;
    }

    private void refreshStatistics() {
        int requestGeneration = ++statisticsRefreshGeneration;
        for (JLabel value : statisticValues.values()) {
            value.setText("Loading…");
        }
        new SwingWorker<Statistics, Void>() {
            @Override
            protected Statistics doInBackground() throws Exception {
                return ProtectedSession.execute(authenticator, authenticatedUser,
                        () -> readDashboardStatistics(statsDAO));
            }

            @Override
            protected void done() {
                if (authenticatedUser == null || requestGeneration != statisticsRefreshGeneration) {
                    return;
                }
                try {
                    Statistics statistics = get();
                    setStatistic("totalStudents", statistics.totalStudents());
                    setStatistic("totalTeachers", statistics.totalTeachers());
                    setStatistic("totalCourses", statistics.totalCourses());
                    setStatistic("totalSessions", statistics.totalSessions());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showStatisticsUnavailable();
                } catch (ExecutionException exception) {
                    if (exception.getCause() instanceof ProtectedSession.ExpiredSessionException) {
                        expireDashboardSession();
                    } else {
                        showStatisticsUnavailable();
                    }
                }
            }
        }.execute();
    }

    private void setStatistic(String key, long value) {
        JLabel label = statisticValues.get(key);
        if (label != null) {
            label.setText(Long.toString(value));
        }
    }

    private void showStatisticsUnavailable() {
        for (JLabel value : statisticValues.values()) {
            value.setText("Unavailable");
        }
    }

    private void showComingSoon(String destination) {
        contentArea.removeAll();
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(BACKGROUND);
        panel.setBorder(BorderFactory.createEmptyBorder(30, 30, 30, 30));
        JPanel message = new JPanel();
        message.setBackground(WHITE);
        message.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(35, 38, 35, 38)));
        message.setLayout(new BoxLayout(message, BoxLayout.Y_AXIS));
        JLabel status = new JLabel("COMING SOON");
        status.setForeground(TURQUOISE);
        status.setFont(new Font("Segoe UI", Font.BOLD, 11));
        JLabel title = new JLabel(comingSoonMessage(destination));
        title.setForeground(TEXT);
        title.setFont(new Font("Segoe UI", Font.BOLD, 24));
        title.setBorder(BorderFactory.createEmptyBorder(8, 0, 5, 0));
        JLabel detail = new JLabel("This module is not available yet.");
        detail.setForeground(SECONDARY_TEXT);
        detail.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        message.add(status);
        message.add(title);
        message.add(detail);
        panel.add(message, BorderLayout.NORTH);
        contentArea.add(panel, BorderLayout.CENTER);
        contentArea.revalidate();
        contentArea.repaint();
    }

    private void refreshNavigationSelection() {
        for (Map.Entry<String, JButton> entry : buttonsByDestination.entrySet()) {
            boolean selected = entry.getKey().equals(selectedDestination);
            UiTheme.setButtonPalette(entry.getValue(), selected ? BLUE : NAVY, WHITE);
        }
    }

    private void logout() {
        AuthenticatedUser user = authenticatedUser;
        authenticatedUser = null;
        clearSessionDisposeWindowsAndReturnToLogin(authenticator, user, moduleWindows, () -> {
            dispose();
            new LoginFrame(authenticator).setVisible(true);
        });
    }

    private void openModuleWindow(JFrame frame) {
        moduleWindows.register(frame, frame::dispose);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { handleModuleWindowClosed(frame); }
        });
        frame.setVisible(true);
    }

    private void handleModuleWindowClosed(JFrame frame) {
        moduleWindows.unregister(frame);
        if (!isValidSession(authenticator, authenticatedUser)) return;
        selectedDestination = "Dashboard";
        refreshNavigationSelection();
        showDashboard();
    }

    private void refreshDashboard() {
        if (!isValidSession(authenticator, authenticatedUser)) {
            expireDashboardSession();
            return;
        }
        selectedDestination = "Dashboard";
        refreshNavigationSelection();
        showDashboard();
    }

    private void expireDashboardSession() {
        JOptionPane.showMessageDialog(this, ProtectedSession.EXPIRED_MESSAGE,
                "Session expired", JOptionPane.WARNING_MESSAGE);
        AuthenticatedUser user = authenticatedUser;
        authenticatedUser = null;
        clearSessionDisposeWindowsAndReturnToLogin(authenticator, user, moduleWindows, () -> {
            dispose();
            new LoginFrame(authenticator).setVisible(true);
        });
    }

    /** Registry kept separate so logout cleanup can be tested without a display device. */
    static final class ModuleWindowRegistry {
        private final Map<Object, Runnable> windows = new LinkedHashMap<>();

        void register(Object key, Runnable dispose) { windows.put(key, dispose); }
        void unregister(Object key) { windows.remove(key); }
        int size() { return windows.size(); }
        void disposeAll() {
            List<Runnable> disposers = new ArrayList<>(windows.values());
            windows.clear();
            for (Runnable dispose : disposers) dispose.run();
        }
    }
}
