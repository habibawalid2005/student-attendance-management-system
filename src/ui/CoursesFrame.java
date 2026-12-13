package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import database.CourseDAO;
import database.TeacherDAO;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import models.Course;
import models.Teacher;

/** Admin-only course directory and teacher assignment management. */
@SuppressWarnings("serial")
public final class CoursesFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    private static final Color NAVY = new Color(0x102A43);
    private static final Color BLUE = new Color(0x2563EB);
    private static final Color DARK_BLUE = new Color(0x173B67);
    private static final Color TURQUOISE = new Color(0x18A6A6);
    private static final Color BACKGROUND = new Color(0xF4F7FB);
    private static final Color WHITE = new Color(0xFFFFFF);
    private static final Color TEXT = new Color(0x1E293B);
    private static final Color MUTED = new Color(0x64748B);
    private static final Color BORDER = new Color(0xE2E8F0);
    private static final Color DANGER = new Color(0xDC2626);
    private final CourseProvider provider;
    private final DefaultTableModel courseTableModel;
    private final DefaultTableModel teacherTableModel;
    private final JTable coursesTable;
    private final JTable teachersTable;
    private final TableRowSorter<DefaultTableModel> courseSorter;
    private final JTextField courseCodeField = new JTextField();
    private final JTextField courseNameField = new JTextField();
    private final JTextArea descriptionField = new JTextArea(4, 20);
    private final JTextField creditHoursField = new JTextField();
    private final JTextField searchField = new JTextField();
    private final JButton addButton = actionButton("Add course", BLUE, WHITE);
    private final JButton updateButton = actionButton("Update", DARK_BLUE, WHITE);
    private final JButton deleteButton = actionButton("Delete", DANGER, WHITE);
    private final JButton clearButton = actionButton("Clear form", WHITE, NAVY);
    private final JButton searchButton = actionButton("Search", BLUE, WHITE);
    private final JButton clearSearchButton = actionButton("Clear search", WHITE, NAVY);
    private final JButton reloadButton = actionButton("Reload", WHITE, NAVY);
    private final JButton assignButton = actionButton("Assign teacher", TURQUOISE, WHITE);
    private final JButton removeAssignmentButton = actionButton("Remove assignment", WHITE, NAVY);
    private final JComboBox<TeacherOption> teacherChoice = new JComboBox<>();
    private final JPanel courseTableDisplay = new JPanel(new java.awt.CardLayout());
    private final JLabel courseEmptyTitle = new JLabel("No course records yet", SwingConstants.CENTER);
    private final JLabel courseEmptyMessage = new JLabel("Add a course to build the course directory.",
            SwingConstants.CENTER);
    private final JLabel assignmentEmptyTitle = new JLabel("Select a course", SwingConstants.CENTER);
    private final JLabel assignmentEmptyMessage = new JLabel("Assigned teachers will appear here.",
            SwingConstants.CENTER);
    private final JPanel assignmentDisplay = new JPanel(new java.awt.CardLayout());
    private final JLabel totalCoursesValue = statValue("0");
    private final JLabel teacherAssignmentsValue = statValue("0");
    private final JLabel unassignedCoursesValue = statValue("0");
    private final JLabel courseCountLabel = new JLabel("Loading course records...");
    private final JLabel assignmentCountLabel = new JLabel("Select a course to manage its teachers");
    private final Timer searchDebounce = new Timer(300, event -> applySearch());
    private Long selectedCourseId;
    private int searchRequest;
    private int assignmentRequest;

    public CoursesFrame(AdminAuthenticator authenticator, AuthenticatedUser authenticatedUser) {
        super("Course Management");
        requireAdminSession(authenticator, authenticatedUser);
        provider = new SQLiteCourseProvider(authenticator, authenticatedUser, new CourseDAO(), new TeacherDAO());
        courseTableModel = new DefaultTableModel(new Object[] {
                "ID", "Course Code", "Course Name", "Description", "Credits", "Assigned Teachers" }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        teacherTableModel = new DefaultTableModel(new Object[] { "ID", "Name", "Email", "Department" }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        coursesTable = new JTable(courseTableModel);
        teachersTable = new JTable(teacherTableModel);
        courseSorter = new TableRowSorter<>(courseTableModel);

        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1120, 740));
        setSize(1450, 900);
        setLocationRelativeTo(null);
        getContentPane().setBackground(BACKGROUND);
        setLayout(new BorderLayout());
        add(buildHeader(), BorderLayout.NORTH);
        add(buildWorkspace(), BorderLayout.CENTER);
        wireEvents();
        searchDebounce.setRepeats(false);
        setBusy(true);
        loadCourses(false);
    }

    static void requireAdminSession(AdminAuthenticator authenticator, AuthenticatedUser user) {
        ProtectedSession.requireActive(authenticator, user);
        if (user.role() != Role.ADMIN) {
            throw new SecurityException("Course management is available to authenticated Admin users only.");
        }
    }

    static boolean isAuthorizedForCourseManagement(AdminAuthenticator authenticator, AuthenticatedUser user) {
        try {
            requireAdminSession(authenticator, user);
            return true;
        } catch (SecurityException exception) {
            return false;
        }
    }

    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout(24, 0));
        header.setBackground(NAVY);
        header.setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));
        JPanel titleGroup = new JPanel();
        titleGroup.setOpaque(false);
        titleGroup.setLayout(new BoxLayout(titleGroup, BoxLayout.Y_AXIS));
        JLabel eyebrow = new JLabel("UNIVERSITY ADMINISTRATION  /  DIRECTORY");
        eyebrow.setForeground(TURQUOISE);
        eyebrow.setFont(new Font("Segoe UI", Font.BOLD, 11));
        JLabel title = new JLabel("Course Management");
        title.setForeground(WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 28));
        title.setBorder(BorderFactory.createEmptyBorder(5, 0, 3, 0));
        JLabel subtitle = new JLabel("Manage course details and teacher assignments");
        subtitle.setForeground(WHITE);
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        titleGroup.add(eyebrow);
        titleGroup.add(title);
        titleGroup.add(subtitle);
        JPanel badge = new JPanel(new BorderLayout(0, 3));
        badge.setBackground(NAVY);
        badge.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(TURQUOISE),
                BorderFactory.createEmptyBorder(10, 16, 10, 16)));
        JLabel badgeTitle = new JLabel("COURSE CATALOG", SwingConstants.CENTER);
        badgeTitle.setForeground(WHITE);
        badgeTitle.setFont(new Font("Segoe UI", Font.BOLD, 11));
        JLabel badgeCaption = new JLabel("Administration workspace", SwingConstants.CENTER);
        badgeCaption.setForeground(WHITE);
        badgeCaption.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        badge.add(badgeTitle, BorderLayout.CENTER);
        badge.add(badgeCaption, BorderLayout.SOUTH);
        header.add(titleGroup, BorderLayout.CENTER);
        header.add(badge, BorderLayout.EAST);
        return header;
    }

    private JComponent buildWorkspace() {
        JPanel workspace = new JPanel(new BorderLayout(0, 18));
        workspace.setBackground(BACKGROUND);
        workspace.setBorder(BorderFactory.createEmptyBorder(22, 26, 24, 26));
        JPanel stats = new JPanel(new java.awt.GridLayout(1, 3, 14, 0));
        stats.setOpaque(false);
        stats.add(statCard("TOTAL COURSES", totalCoursesValue, "Courses in the catalog", BLUE, "CR"));
        stats.add(statCard("TEACHER ASSIGNMENTS", teacherAssignmentsValue, "Course-teacher links", TURQUOISE, "TA"));
        stats.add(statCard("UNASSIGNED COURSES", unassignedCoursesValue, "Courses with no teacher", DARK_BLUE, "UA"));
        workspace.add(stats, BorderLayout.NORTH);

        JPanel form = buildFormCard();
        JPanel courseList = buildCourseTableCard();
        JPanel assignments = buildAssignmentsCard();
        JSplitPane directoryAndAssignments = new JSplitPane(JSplitPane.VERTICAL_SPLIT, courseList, assignments);
        directoryAndAssignments.setResizeWeight(0.58);
        directoryAndAssignments.setDividerSize(8);
        directoryAndAssignments.setBorder(null);
        directoryAndAssignments.setBackground(BACKGROUND);
        directoryAndAssignments.setContinuousLayout(true);
        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, form, directoryAndAssignments);
        mainSplit.setResizeWeight(0.29);
        mainSplit.setDividerSize(8);
        mainSplit.setBorder(null);
        mainSplit.setBackground(BACKGROUND);
        mainSplit.setContinuousLayout(true);
        mainSplit.setOneTouchExpandable(true);
        workspace.add(mainSplit, BorderLayout.CENTER);
        return workspace;
    }

    private JPanel statCard(String titleText, JLabel value, String caption, Color accent, String glyph) {
        JPanel card = cardPanel(new BorderLayout(12, 0));
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(15, 18, 15, 18)));
        JPanel marker = new JPanel();
        marker.setBackground(accent);
        marker.setPreferredSize(new Dimension(4, 54));
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(titleText);
        title.setForeground(MUTED);
        title.setFont(new Font("Segoe UI", Font.BOLD, 10));
        value.setForeground(TEXT);
        value.setFont(new Font("Segoe UI", Font.BOLD, 25));
        JLabel detail = new JLabel(caption);
        detail.setForeground(MUTED);
        detail.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        text.add(title);
        text.add(value);
        text.add(detail);
        JPanel icon = new JPanel(new BorderLayout());
        icon.setBackground(BACKGROUND);
        icon.setPreferredSize(new Dimension(42, 42));
        JLabel mark = new JLabel(glyph, SwingConstants.CENTER);
        mark.setForeground(accent);
        mark.setFont(new Font("Segoe UI", Font.BOLD, 12));
        icon.add(mark, BorderLayout.CENTER);
        card.add(marker, BorderLayout.WEST);
        card.add(text, BorderLayout.CENTER);
        card.add(icon, BorderLayout.EAST);
        return card;
    }

    private static JLabel statValue(String text) {
        JLabel value = new JLabel(text);
        value.setAlignmentX(LEFT_ALIGNMENT);
        return value;
    }

    private JPanel buildFormCard() {
        JPanel card = cardPanel(new BorderLayout(0, 14));
        card.setMinimumSize(new Dimension(300, 360));
        card.setPreferredSize(new Dimension(355, 560));
        card.add(sectionHeading("Course details", "Create a course or select one to edit"), BorderLayout.NORTH);
        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        int row = 0;
        row = addField(fields, gbc, row, "COURSE CODE", courseCodeField, "e.g. CS101");
        row = addField(fields, gbc, row, "COURSE NAME", courseNameField, "Introduction to Computing");
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 6, 0);
        JLabel descriptionLabel = new JLabel("DESCRIPTION (OPTIONAL)");
        styleLabel(descriptionLabel);
        fields.add(descriptionLabel, gbc);
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 12, 0);
        descriptionField.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        descriptionField.setForeground(TEXT);
        UiTheme.styleTextComponent(descriptionField);
        descriptionField.setLineWrap(true);
        descriptionField.setWrapStyleWord(true);
        descriptionField.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(8, 11, 8, 11)));
        fields.add(new JScrollPane(descriptionField), gbc);
        addField(fields, gbc, row, "CREDIT HOURS (OPTIONAL)", creditHoursField, "e.g. 3");
        JScrollPane scroll = new JScrollPane(fields, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        card.add(scroll, BorderLayout.CENTER);
        JPanel actions = new JPanel(new java.awt.GridLayout(0, 2, 9, 9));
        actions.setOpaque(false);
        actions.add(addButton);
        actions.add(updateButton);
        actions.add(deleteButton);
        actions.add(clearButton);
        card.add(actions, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildCourseTableCard() {
        JPanel card = cardPanel(new BorderLayout(0, 12));
        JPanel heading = new JPanel(new BorderLayout(0, 12));
        heading.setOpaque(false);
        heading.add(sectionHeading("Course directory", "Search, sort and select a course"), BorderLayout.NORTH);
        JPanel searchLine = new JPanel(new BorderLayout(8, 0));
        searchLine.setOpaque(false);
        searchField.setToolTipText("Search course code, name or description");
        styleInput(searchField, "Search courses");
        searchLine.add(searchField, BorderLayout.CENTER);
        JPanel actions = new JPanel(new java.awt.GridLayout(1, 3, 7, 0));
        actions.setOpaque(false);
        searchButton.setPreferredSize(new Dimension(88, 40));
        clearSearchButton.setPreferredSize(new Dimension(105, 40));
        reloadButton.setPreferredSize(new Dimension(82, 40));
        actions.add(searchButton);
        actions.add(clearSearchButton);
        actions.add(reloadButton);
        searchLine.add(actions, BorderLayout.EAST);
        heading.add(searchLine, BorderLayout.SOUTH);
        card.add(heading, BorderLayout.NORTH);

        configureCourseTable();
        JScrollPane tableScroll = new JScrollPane(coursesTable,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tableScroll.setBorder(BorderFactory.createLineBorder(BORDER));
        tableScroll.getViewport().setBackground(WHITE);
        courseTableDisplay.setBackground(WHITE);
        courseTableDisplay.add(tableScroll, "table");
        courseTableDisplay.add(buildEmptyState(courseEmptyTitle, courseEmptyMessage), "empty");
        card.add(courseTableDisplay, BorderLayout.CENTER);
        courseCountLabel.setForeground(MUTED);
        courseCountLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        card.add(courseCountLabel, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildAssignmentsCard() {
        JPanel card = cardPanel(new BorderLayout(0, 10));
        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.setOpaque(false);
        top.add(sectionHeading("Teacher assignments", "Assign multiple teachers to the selected course"),
                BorderLayout.WEST);
        JPanel controls = new JPanel(new java.awt.GridLayout(1, 3, 7, 0));
        controls.setOpaque(false);
        teacherChoice.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        teacherChoice.setBackground(WHITE);
        teacherChoice.setPreferredSize(new Dimension(220, 40));
        UiTheme.styleComboBox(teacherChoice);
        controls.add(teacherChoice);
        controls.add(assignButton);
        controls.add(removeAssignmentButton);
        top.add(controls, BorderLayout.EAST);
        card.add(top, BorderLayout.NORTH);
        configureTeacherTable();
        JScrollPane scroll = new JScrollPane(teachersTable,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        scroll.getViewport().setBackground(WHITE);
        assignmentDisplay.setBackground(WHITE);
        assignmentDisplay.add(scroll, "table");
        assignmentDisplay.add(buildEmptyState(assignmentEmptyTitle, assignmentEmptyMessage), "empty");
        card.add(assignmentDisplay, BorderLayout.CENTER);
        assignmentCountLabel.setForeground(MUTED);
        assignmentCountLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        card.add(assignmentCountLabel, BorderLayout.SOUTH);
        setAssignmentControlsEnabled(false);
        return card;
    }

    private JPanel buildEmptyState(JLabel title, JLabel subtitle) {
        JPanel panel = new JPanel(new java.awt.GridBagLayout());
        panel.setBackground(WHITE);
        panel.setBorder(BorderFactory.createLineBorder(BORDER));
        JPanel message = new JPanel();
        message.setOpaque(false);
        message.setLayout(new BoxLayout(message, BoxLayout.Y_AXIS));
        title.setForeground(TEXT);
        title.setFont(new Font("Segoe UI", Font.BOLD, 17));
        title.setAlignmentX(CENTER_ALIGNMENT);
        subtitle.setForeground(MUTED);
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        subtitle.setAlignmentX(CENTER_ALIGNMENT);
        message.add(title);
        message.add(Box.createVerticalStrut(7));
        message.add(subtitle);
        panel.add(message);
        return panel;
    }

    private void configureCourseTable() {
        coursesTable.setRowSorter(courseSorter);
        coursesTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        styleTable(coursesTable);
        int[] widths = { 62, 125, 200, 180, 80, 280 };
        for (int index = 0; index < widths.length; index++) {
            coursesTable.getColumnModel().getColumn(index).setPreferredWidth(widths[index]);
            coursesTable.getColumnModel().getColumn(index).setMinWidth(widths[index]);
        }
    }

    private void configureTeacherTable() {
        teachersTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        styleTable(teachersTable);
        int[] widths = { 65, 190, 250, 140 };
        for (int index = 0; index < widths.length; index++) {
            teachersTable.getColumnModel().getColumn(index).setPreferredWidth(widths[index]);
            teachersTable.getColumnModel().getColumn(index).setMinWidth(widths[index]);
        }
    }

    private static void styleTable(JTable table) {
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setRowHeight(36);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setForeground(TEXT);
        table.setBackground(WHITE);
        table.setGridColor(BORDER);
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.setSelectionBackground(BLUE);
        table.setSelectionForeground(WHITE);
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setBackground(BACKGROUND);
        table.getTableHeader().setForeground(DARK_BLUE);
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 11));
        table.getTableHeader().setPreferredSize(new Dimension(0, 39));
        UiTheme.styleTable(table);
        javax.swing.table.DefaultTableCellRenderer renderer = new javax.swing.table.DefaultTableCellRenderer() {
            @Override
            public java.awt.Component getTableCellRendererComponent(JTable current, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(current, value, selected, focused, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 9, 0, 9));
                setBackground(selected ? current.getSelectionBackground() : (row % 2 == 0 ? WHITE : BACKGROUND));
                setForeground(selected ? current.getSelectionForeground() : TEXT);
                return this;
            }
        };
        for (int index = 0; index < table.getColumnCount(); index++) {
            table.getColumnModel().getColumn(index).setCellRenderer(renderer);
        }
    }

    private int addField(JPanel panel, GridBagConstraints gbc, int row, String label,
            JComponent input, String placeholder) {
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 6, 0);
        JLabel title = new JLabel(label);
        styleLabel(title);
        panel.add(title, gbc);
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 12, 0);
        if (input instanceof JTextField textField) {
            styleInput(textField, placeholder);
        }
        panel.add(input, gbc);
        return row;
    }

    private static void styleLabel(JLabel label) {
        label.setForeground(MUTED);
        label.setFont(new Font("Segoe UI", Font.BOLD, 10));
    }

    private JPanel sectionHeading(String titleText, String description) {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(titleText);
        title.setFont(new Font("Segoe UI", Font.BOLD, 17));
        title.setForeground(DARK_BLUE);
        JLabel hint = new JLabel(description);
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        hint.setForeground(MUTED);
        hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        panel.add(title);
        panel.add(hint);
        return panel;
    }

    private JPanel cardPanel(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(16, 16, 16, 16)));
        return panel;
    }

    private static void styleInput(JTextField field, String placeholder) {
        field.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        field.setForeground(TEXT);
        field.setCaretColor(BLUE);
        field.setBackground(WHITE);
        UiTheme.styleTextComponent(field);
        field.setPreferredSize(new Dimension(0, 40));
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        if (placeholder != null) field.setToolTipText(placeholder);
    }

    private static JButton actionButton(String title, Color background, Color foreground) {
        JButton button = new JButton(title);
        button.setUI(new BasicButtonUI());
        button.setFont(new Font("Segoe UI", Font.BOLD, 11));
        button.setBackground(background);
        button.setForeground(foreground);
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setFocusPainted(false);
        button.setRolloverEnabled(false);
        button.setBorderPainted(true);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(background.equals(WHITE) ? BORDER : background),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.setPreferredSize(new Dimension(0, 40));
        button.setMinimumSize(new Dimension(78, 38));
        UiTheme.styleButton(button, background, foreground);
        return button;
    }

    private void wireEvents() {
        addButton.addActionListener(event -> addCourse());
        updateButton.addActionListener(event -> updateCourse());
        deleteButton.addActionListener(event -> deleteCourse());
        clearButton.addActionListener(event -> clearForm(true));
        searchButton.addActionListener(event -> applySearch());
        clearSearchButton.addActionListener(event -> {
            searchField.setText("");
            searchDebounce.stop();
            applySearch();
        });
        reloadButton.addActionListener(event -> {
            searchField.setText("");
            searchDebounce.stop();
            loadCourses(true);
        });
        assignButton.addActionListener(event -> assignTeacher());
        removeAssignmentButton.addActionListener(event -> removeTeacherAssignment());
        searchField.addActionListener(event -> applySearch());
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) { searchDebounce.restart(); }
            @Override
            public void removeUpdate(DocumentEvent event) { searchDebounce.restart(); }
            @Override
            public void changedUpdate(DocumentEvent event) { searchDebounce.restart(); }
        });
        coursesTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) showSelectedCourse();
        });
        teachersTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                removeAssignmentButton.setEnabled(selectedCourseId != null && teachersTable.getSelectedRow() >= 0);
            }
        });
    }

    private void addCourse() {
        CourseInput input = readAndValidateForm();
        if (input == null) return;
        runCourseOperation("Add course", () -> {
            provider.add(input);
            return "Course " + input.courseCode() + " was added successfully.";
        });
    }

    private void updateCourse() {
        if (selectedCourseId == null) {
            showMessage("Select a course from the table before updating.", "No course selected",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        CourseInput input = readAndValidateForm();
        if (input == null) return;
        long id = selectedCourseId;
        runCourseOperation("Update course", () -> {
            provider.update(id, input);
            return "Course " + input.courseCode() + " was updated successfully.";
        });
    }

    private void deleteCourse() {
        if (selectedCourseId == null) {
            showMessage("Select a course from the table before deleting.", "No course selected",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        long id = selectedCourseId;
        if (JOptionPane.showConfirmDialog(this,
                "Delete this course? Related enrollments, sessions or teacher assignments may prevent deletion.",
                "Confirm deletion", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) {
            return;
        }
        runCourseOperation("Delete course", () -> {
            provider.delete(id);
            return "Course deleted successfully.";
        });
    }

    private CourseInput readAndValidateForm() {
        String code = courseCodeField.getText().trim();
        String name = courseNameField.getText().trim();
        String description = descriptionField.getText().trim();
        String creditText = creditHoursField.getText().trim();
        if (code.isEmpty() || name.isEmpty()) {
            showMessage("Course code and course name are required.", "Required information missing",
                    JOptionPane.WARNING_MESSAGE);
            return null;
        }
        Integer creditHours = null;
        if (!creditText.isEmpty()) {
            try {
                creditHours = Integer.valueOf(creditText);
                if (creditHours <= 0 || creditHours > 100) throw new NumberFormatException();
            } catch (NumberFormatException exception) {
                showMessage("Credit hours must be a whole number from 1 to 100, or left blank.",
                        "Check credit hours", JOptionPane.WARNING_MESSAGE);
                creditHoursField.requestFocusInWindow();
                return null;
            }
        }
        return new CourseInput(code, name, description.isEmpty() ? null : description, creditHours);
    }

    private void showSelectedCourse() {
        int viewRow = coursesTable.getSelectedRow();
        if (viewRow < 0) {
            selectedCourseId = null;
            setAssignmentControlsEnabled(false);
            teacherTableModel.setRowCount(0);
            assignmentCountLabel.setText("Select a course to manage its teachers");
            assignmentEmptyTitle.setText("Select a course");
            assignmentEmptyMessage.setText("Assigned teachers will appear here.");
            ((java.awt.CardLayout) assignmentDisplay.getLayout()).show(assignmentDisplay, "empty");
            return;
        }
        int row = coursesTable.convertRowIndexToModel(viewRow);
        selectedCourseId = ((Number) courseTableModel.getValueAt(row, 0)).longValue();
        courseCodeField.setText(String.valueOf(courseTableModel.getValueAt(row, 1)));
        courseNameField.setText(String.valueOf(courseTableModel.getValueAt(row, 2)));
        descriptionField.setText((String) courseTableModel.getValueAt(row, 3));
        Object creditHours = courseTableModel.getValueAt(row, 4);
        creditHoursField.setText(creditHours == null ? "" : String.valueOf(creditHours));
        loadAssignments(selectedCourseId);
    }

    private void clearForm(boolean clearSearch) {
        coursesTable.clearSelection();
        selectedCourseId = null;
        courseCodeField.setText("");
        courseNameField.setText("");
        descriptionField.setText("");
        creditHoursField.setText("");
        if (clearSearch) searchField.setText("");
        setAssignmentControlsEnabled(false);
        teacherTableModel.setRowCount(0);
        assignmentCountLabel.setText("Select a course to manage its teachers");
        ((java.awt.CardLayout) assignmentDisplay.getLayout()).show(assignmentDisplay, "empty");
    }

    private void applySearch() {
        searchDebounce.stop();
        int request = ++searchRequest;
        long assignmentRequestAtSearch = ++assignmentRequest;
        selectedCourseId = null;
        setAssignmentControlsEnabled(false);
        String keyword = searchField.getText().trim();
        new SwingWorker<List<CourseRow>, Void>() {
            @Override
            protected List<CourseRow> doInBackground() throws Exception {
                return keyword.isEmpty() ? provider.getAllCourses() : provider.searchCourses(keyword);
            }

            @Override
            protected void done() {
                if (request != searchRequest || !isDisplayable()) return;
                try {
                    renderCourses(get());
                    if (assignmentRequestAtSearch == assignmentRequest) clearAssignmentView();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showMessage("The search was interrupted.", "Search failed", JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException exception) {
                    showMessage(userFacingError(rootCause(exception)), "Search failed", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void loadCourses(boolean showSuccess) {
        searchDebounce.stop();
        searchRequest++;
        assignmentRequest++;
        setBusy(true);
        new SwingWorker<List<CourseRow>, Void>() {
            @Override
            protected List<CourseRow> doInBackground() throws Exception { return provider.getAllCourses(); }

            @Override
            protected void done() {
                try {
                    renderCourses(get());
                    clearAssignmentView();
                    if (showSuccess) showMessage("Course records reloaded.", "Reload courses",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showMessage("Loading courses was interrupted.", "Load failed", JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException exception) {
                    showMessage(userFacingError(rootCause(exception)), "Load failed", JOptionPane.ERROR_MESSAGE);
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private void runCourseOperation(String title, CourseAction action) {
        searchDebounce.stop();
        searchRequest++;
        assignmentRequest++;
        setBusy(true);
        new SwingWorker<CourseOperationResult, Void>() {
            @Override
            protected CourseOperationResult doInBackground() throws Exception {
                String message = action.run();
                return new CourseOperationResult(provider.getAllCourses(), message);
            }

            @Override
            protected void done() {
                try {
                    CourseOperationResult result = get();
                    renderCourses(result.courses());
                    clearForm(false);
                    showMessage(result.message(), title, JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showMessage("The operation was interrupted.", "Operation failed", JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException exception) {
                    showMessage(userFacingError(rootCause(exception)), "Operation failed", JOptionPane.ERROR_MESSAGE);
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private void assignTeacher() {
        if (selectedCourseId == null) {
            showMessage("Select a course before assigning teachers.", "No course selected",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        TeacherOption choice = (TeacherOption) teacherChoice.getSelectedItem();
        if (choice == null) {
            showMessage("There are no unassigned teachers available for this course.", "No teacher available",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        long courseId = selectedCourseId;
        runAssignmentOperation("Assign teacher", () -> {
            provider.assignTeacher(courseId, choice.teacherId());
            return choice.name() + " was assigned to the course.";
        });
    }

    private void removeTeacherAssignment() {
        int viewRow = teachersTable.getSelectedRow();
        if (selectedCourseId == null || viewRow < 0) {
            showMessage("Select an assigned teacher to remove.", "No assignment selected",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int row = teachersTable.convertRowIndexToModel(viewRow);
        long teacherId = ((Number) teacherTableModel.getValueAt(row, 0)).longValue();
        long courseId = selectedCourseId;
        runAssignmentOperation("Remove assignment", () -> {
            provider.removeTeacher(courseId, teacherId);
            return "Teacher assignment removed.";
        });
    }

    private void runAssignmentOperation(String title, CourseAction action) {
        long courseId = selectedCourseId;
        assignmentRequest++;
        setAssignmentControlsEnabled(false);
        new SwingWorker<AssignmentOperationResult, Void>() {
            @Override
            protected AssignmentOperationResult doInBackground() throws Exception {
                String message = action.run();
                return new AssignmentOperationResult(provider.getTeachersForCourse(courseId),
                        provider.getTeacherOptions(), message);
            }

            @Override
            protected void done() {
                if (selectedCourseId == null || selectedCourseId != courseId) return;
                try {
                    AssignmentOperationResult result = get();
                    renderAssignments(result.assigned(), result.available());
                    showMessage(result.message(), title, JOptionPane.INFORMATION_MESSAGE);
                    reloadCourseRowsAfterAssignment();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showMessage("The assignment operation was interrupted.", "Operation failed",
                            JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException exception) {
                    showMessage(userFacingError(rootCause(exception)), "Operation failed", JOptionPane.ERROR_MESSAGE);
                    loadAssignments(courseId);
                }
            }
        }.execute();
    }

    private void reloadCourseRowsAfterAssignment() {
        int request = ++searchRequest;
        String query = searchField.getText().trim();
        new SwingWorker<List<CourseRow>, Void>() {
            @Override
            protected List<CourseRow> doInBackground() throws Exception {
                return query.isEmpty() ? provider.getAllCourses() : provider.searchCourses(query);
            }
            @Override
            protected void done() {
                if (request != searchRequest) return;
                try { renderCourses(get()); }
                catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
                catch (ExecutionException exception) {
                    showMessage(userFacingError(rootCause(exception)), "Reload failed", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void loadAssignments(long courseId) {
        int request = ++assignmentRequest;
        setAssignmentControlsEnabled(false);
        assignmentEmptyTitle.setText("Loading assignments");
        assignmentEmptyMessage.setText("Reading assigned teachers from the database.");
        ((java.awt.CardLayout) assignmentDisplay.getLayout()).show(assignmentDisplay, "empty");
        new SwingWorker<AssignmentData, Void>() {
            @Override
            protected AssignmentData doInBackground() throws Exception {
                return new AssignmentData(provider.getTeachersForCourse(courseId), provider.getTeacherOptions());
            }
            @Override
            protected void done() {
                if (request != assignmentRequest || selectedCourseId == null || selectedCourseId != courseId) return;
                try {
                    AssignmentData data = get();
                    renderAssignments(data.assigned(), data.available());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    assignmentEmptyTitle.setText("Assignments unavailable");
                    assignmentEmptyMessage.setText("Loading assignments was interrupted.");
                } catch (ExecutionException exception) {
                    Throwable cause = rootCause(exception);
                    assignmentEmptyTitle.setText("Assignments unavailable");
                    assignmentEmptyMessage.setText(userFacingError(cause));
                }
            }
        }.execute();
    }

    private void renderAssignments(List<TeacherOption> assigned, List<TeacherOption> allTeachers) {
        teacherTableModel.setRowCount(0);
        for (TeacherOption teacher : assigned) {
            teacherTableModel.addRow(new Object[] { teacher.teacherId(), teacher.name(), teacher.email(),
                    teacher.department() });
        }
        java.util.Set<Long> assignedIds = assigned.stream().map(TeacherOption::teacherId)
                .collect(java.util.stream.Collectors.toSet());
        DefaultComboBoxModel<TeacherOption> choices = new DefaultComboBoxModel<>();
        allTeachers.stream().filter(teacher -> !assignedIds.contains(teacher.teacherId()))
                .sorted(Comparator.comparing(TeacherOption::name, String.CASE_INSENSITIVE_ORDER))
                .forEach(choices::addElement);
        teacherChoice.setModel(choices);
        assignmentCountLabel.setText(assigned.size() + (assigned.size() == 1
                ? " teacher assigned" : " teachers assigned"));
        if (assigned.isEmpty()) {
            assignmentEmptyTitle.setText("No teachers assigned");
            assignmentEmptyMessage.setText("Choose a teacher above to make the first assignment.");
            ((java.awt.CardLayout) assignmentDisplay.getLayout()).show(assignmentDisplay, "empty");
        } else {
            ((java.awt.CardLayout) assignmentDisplay.getLayout()).show(assignmentDisplay, "table");
        }
        setAssignmentControlsEnabled(selectedCourseId != null);
    }

    private void clearAssignmentView() {
        teacherTableModel.setRowCount(0);
        teacherChoice.setModel(new DefaultComboBoxModel<>());
        assignmentCountLabel.setText("Select a course to manage its teachers");
        assignmentEmptyTitle.setText("Select a course");
        assignmentEmptyMessage.setText("Assigned teachers will appear here.");
        ((java.awt.CardLayout) assignmentDisplay.getLayout()).show(assignmentDisplay, "empty");
        setAssignmentControlsEnabled(false);
    }

    private void setAssignmentControlsEnabled(boolean enabled) {
        teacherChoice.setEnabled(enabled && teacherChoice.getItemCount() > 0);
        assignButton.setEnabled(enabled && teacherChoice.getItemCount() > 0);
        removeAssignmentButton.setEnabled(enabled && teachersTable.getSelectedRow() >= 0);
    }

    private void renderCourses(List<CourseRow> courses) {
        Long selectedId = selectedCourseId;
        courseTableModel.setRowCount(0);
        courses.stream().sorted(Comparator.comparing(CourseRow::courseCode, String.CASE_INSENSITIVE_ORDER))
                .forEach(course -> courseTableModel.addRow(new Object[] { course.courseId(), course.courseCode(),
                        course.courseName(), course.description(), course.creditHours(),
                        course.teachers().isEmpty() ? "No teachers assigned"
                                : String.join("; ", course.teachers().stream().map(TeacherOption::name).toList()) }));
        long assignments = courses.stream().mapToLong(course -> course.teachers().size()).sum();
        totalCoursesValue.setText(Integer.toString(courses.size()));
        teacherAssignmentsValue.setText(Long.toString(assignments));
        unassignedCoursesValue.setText(Long.toString(courses.stream().filter(course -> course.teachers().isEmpty()).count()));
        boolean searching = !searchField.getText().isBlank();
        if (courses.isEmpty() && searching) {
            courseEmptyTitle.setText("No matching courses");
            courseEmptyMessage.setText("Try another search term or clear the search.");
        } else {
            courseEmptyTitle.setText("No course records yet");
            courseEmptyMessage.setText("Add a course to build the course directory.");
        }
        ((java.awt.CardLayout) courseTableDisplay.getLayout()).show(courseTableDisplay,
                courses.isEmpty() ? "empty" : "table");
        courseCountLabel.setText(courses.size() + (courses.size() == 1 ? " course" : " courses"));
        if (selectedId != null) {
            for (int row = 0; row < courseTableModel.getRowCount(); row++) {
                if (((Number) courseTableModel.getValueAt(row, 0)).longValue() == selectedId) {
                    int viewRow = coursesTable.convertRowIndexToView(row);
                    if (viewRow >= 0) coursesTable.setRowSelectionInterval(viewRow, viewRow);
                    break;
                }
            }
        }
    }

    private void setBusy(boolean busy) {
        addButton.setEnabled(!busy);
        updateButton.setEnabled(!busy);
        deleteButton.setEnabled(!busy);
        clearButton.setEnabled(!busy);
        searchButton.setEnabled(!busy);
        clearSearchButton.setEnabled(!busy);
        reloadButton.setEnabled(!busy);
        coursesTable.setEnabled(!busy);
        if (busy) setAssignmentControlsEnabled(false);
        else if (selectedCourseId != null) setAssignmentControlsEnabled(true);
    }

    private void showMessage(String message, String title, int type) {
        if (ProtectedSession.closeIfExpired(this, message, title)) return;
        JOptionPane.showMessageDialog(this, message, title, type);
    }

    private static Throwable rootCause(ExecutionException exception) {
        return exception.getCause() == null ? exception : exception.getCause();
    }

    private static String userFacingError(Throwable failure) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) return "The operation could not be completed.";
        String normalized = message.toLowerCase(Locale.ROOT);
        if (normalized.contains("course code already exists")
                || normalized.contains("unique constraint failed: courses.course_code")) {
            return "A course with this course code already exists.";
        }
        if (normalized.contains("already assigned")
                || normalized.contains("unique constraint failed: course_teachers.course_id")) {
            return "This teacher is already assigned to this course.";
        }
        if (normalized.contains("foreign key") || normalized.contains("still referenced")) {
            return "This course is linked to enrollments, sessions or teacher assignments and cannot be deleted until those links are removed.";
        }
        return message;
    }

    @FunctionalInterface
    private interface CourseAction { String run() throws Exception; }

    record CourseInput(String courseCode, String courseName, String description, Integer creditHours) { }
    record CourseRow(long courseId, String courseCode, String courseName, String description, Integer creditHours,
            List<TeacherOption> teachers) { }
    record TeacherOption(long teacherId, String name, String email, String department) {
        @Override public String toString() { return name + "  ·  " + department; }
    }
    record AssignmentData(List<TeacherOption> assigned, List<TeacherOption> available) { }
    record AssignmentOperationResult(List<TeacherOption> assigned, List<TeacherOption> available, String message) { }
    record CourseOperationResult(List<CourseRow> courses, String message) { }

    interface CourseProvider {
        List<CourseRow> getAllCourses() throws Exception;
        List<CourseRow> searchCourses(String keyword) throws Exception;
        Course add(CourseInput input) throws Exception;
        Course update(long courseId, CourseInput input) throws Exception;
        void delete(long courseId) throws Exception;
        List<TeacherOption> getTeachersForCourse(long courseId) throws Exception;
        List<TeacherOption> getTeacherOptions() throws Exception;
        void assignTeacher(long courseId, long teacherId) throws Exception;
        void removeTeacher(long courseId, long teacherId) throws Exception;
    }

    static final class SQLiteCourseProvider implements CourseProvider {
        private final AdminAuthenticator authenticator;
        private final AuthenticatedUser user;
        private final CourseDAO courseDAO;
        private final TeacherDAO teacherDAO;

        SQLiteCourseProvider(AdminAuthenticator authenticator, AuthenticatedUser user,
                CourseDAO courseDAO, TeacherDAO teacherDAO) {
            requireAdminSession(authenticator, user);
            this.authenticator = authenticator;
            this.user = user;
            this.courseDAO = java.util.Objects.requireNonNull(courseDAO, "courseDAO must not be null");
            this.teacherDAO = java.util.Objects.requireNonNull(teacherDAO, "teacherDAO must not be null");
        }

        @Override public List<CourseRow> getAllCourses() throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> map(courseDAO.getAllCourses()));
        }
        @Override public List<CourseRow> searchCourses(String keyword) throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> map(courseDAO.searchCourses(keyword)));
        }

        private List<CourseRow> map(List<Course> courses) throws SQLException {
            List<CourseRow> rows = new ArrayList<>(courses.size());
            for (Course course : courses) {
                List<TeacherOption> teachers = courseDAO.getTeachersForCourse(course.getCourseId()).stream()
                        .map(CoursesFrame::teacherOption).toList();
                rows.add(new CourseRow(course.getCourseId(), course.getCourseCode(), course.getCourseName(),
                        course.getDescription(), course.getCreditHours(), teachers));
            }
            return List.copyOf(rows);
        }

        @Override public Course add(CourseInput input) throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> {
                Course course = toModel(0, input);
                courseDAO.addCourse(course);
                return course;
            });
        }
        @Override public Course update(long courseId, CourseInput input) throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> {
                Course course = toModel(courseId, input);
                courseDAO.updateCourse(course);
                return course;
            });
        }
        @Override public void delete(long courseId) throws SQLException {
            ProtectedSession.execute(authenticator, user, () -> { courseDAO.deleteCourse(courseId); return null; });
        }
        @Override public List<TeacherOption> getTeachersForCourse(long courseId) throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> courseDAO.getTeachersForCourse(courseId)
                    .stream().map(CoursesFrame::teacherOption).toList());
        }
        @Override public List<TeacherOption> getTeacherOptions() throws SQLException {
            return ProtectedSession.execute(authenticator, user,
                    () -> teacherDAO.getAllTeachers().stream().map(CoursesFrame::teacherOption).toList());
        }
        @Override public void assignTeacher(long courseId, long teacherId) throws SQLException {
            ProtectedSession.execute(authenticator, user, () -> {
                courseDAO.assignTeacherToCourse(courseId, teacherId);
                return null;
            });
        }
        @Override public void removeTeacher(long courseId, long teacherId) throws SQLException {
            ProtectedSession.execute(authenticator, user, () -> {
                courseDAO.removeTeacherFromCourse(courseId, teacherId);
                return null;
            });
        }
    }

    private static Course toModel(long courseId, CourseInput input) {
        return new Course(courseId, input.courseCode(), input.courseName(), input.description(), input.creditHours());
    }

    private static TeacherOption teacherOption(Teacher teacher) {
        return new TeacherOption(teacher.getTeacherId(), teacher.getName(), teacher.getEmail(), teacher.getDepartment());
    }
}
