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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import models.Course;
import models.Teacher;

/** Admin-only teacher management view backed by the local SQLite database. */
@SuppressWarnings("serial")
public final class TeachersFrame extends JFrame {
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
    private static final Color DANGER = new Color(0xDC2626);
    private static final Color SUCCESS = new Color(0x16A34A);
    private static final List<String> DEPARTMENTS = List.of("Software", "Network");

    private final TeacherProvider provider;
    private final DefaultTableModel tableModel;
    private final JTable teachersTable;
    private final TableRowSorter<DefaultTableModel> sorter;
    private final JTextField nameField = new JTextField();
    private final JTextField emailField = new JTextField();
    private final JTextField phoneField = new JTextField();
    private final JComboBox<String> departmentField = new JComboBox<>(DEPARTMENTS.toArray(String[]::new));
    private final JTextField usernameField = new JTextField();
    private final JPasswordField passwordField = new JPasswordField();
    private final JTextField searchField = new JTextField();
    private final JButton addButton = actionButton("Add teacher", BLUE, WHITE);
    private final JButton updateButton = actionButton("Update", DARK_BLUE, WHITE);
    private final JButton deleteButton = actionButton("Delete", DANGER, WHITE);
    private final JButton clearButton = actionButton("Clear form", WHITE, NAVY);
    private final JButton refreshButton = actionButton("Reload", WHITE, NAVY);
    private final JButton searchButton = actionButton("Search", BLUE, WHITE);
    private final JButton clearSearchButton = actionButton("Clear search", WHITE, NAVY);
    private final JPanel tableDisplay = new JPanel(new java.awt.CardLayout());
    private final JLabel emptyTitle = new JLabel("No teacher records yet", SwingConstants.CENTER);
    private final JLabel emptyMessage = new JLabel("Add a teacher to start building the directory.",
            SwingConstants.CENTER);
    private final JLabel countLabel = new JLabel("Loading teacher records...");
    private final JLabel totalTeachersValue = statValue("0");
    private final JLabel totalAssignmentsValue = statValue("0");
    private final JLabel departmentsValue = statValue("0");
    private final Timer searchDebounce = new Timer(300, event -> applySearch());
    private Long selectedTeacherId;
    private int searchRequest;

    /** Requires a current Admin session issued by the supplied authenticator. */
    public TeachersFrame(AdminAuthenticator authenticator, AuthenticatedUser authenticatedUser) {
        super("Teacher Management");
        requireAdminSession(authenticator, authenticatedUser);
        provider = new SQLiteTeacherProvider(authenticator, authenticatedUser, new TeacherDAO(), new CourseDAO());
        tableModel = new DefaultTableModel(
                new Object[] { "ID", "Name", "Email", "Phone", "Department", "Username", "Assigned Courses" }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        teachersTable = new JTable(tableModel);
        sorter = new TableRowSorter<>(tableModel);

        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1080, 720));
        setSize(1360, 860);
        setLocationRelativeTo(null);
        getContentPane().setBackground(BACKGROUND);
        setLayout(new BorderLayout());
        add(buildHeader(), BorderLayout.NORTH);
        add(buildWorkspace(), BorderLayout.CENTER);
        wireEvents();
        searchDebounce.setRepeats(false);
        setBusy(true);
        loadTeachers(false);
    }

    static List<String> allowedDepartments() {
        return DEPARTMENTS;
    }

    static void requireAdminSession(AdminAuthenticator authenticator, AuthenticatedUser user) {
        ProtectedSession.requireActive(authenticator, user);
        if (user.role() != Role.ADMIN) {
            throw new SecurityException("Teacher management is available to authenticated Admin users only.");
        }
    }

    static boolean isAuthorizedForTeacherManagement(AdminAuthenticator authenticator, AuthenticatedUser user) {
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
        JLabel title = new JLabel("Teacher Management");
        title.setForeground(WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 28));
        title.setBorder(BorderFactory.createEmptyBorder(5, 0, 3, 0));
        JLabel subtitle = new JLabel("Manage teacher accounts, departments and course assignments");
        subtitle.setForeground(WHITE);
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        titleGroup.add(eyebrow);
        titleGroup.add(title);
        titleGroup.add(subtitle);
        JPanel badge = new JPanel(new BorderLayout(0, 3));
        badge.setBackground(NAVY);
        badge.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(TURQUOISE),
                BorderFactory.createEmptyBorder(10, 16, 10, 16)));
        JLabel badgeTitle = new JLabel("TEACHER DIRECTORY", SwingConstants.CENTER);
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
        stats.add(statCard("TOTAL TEACHERS", totalTeachersValue, "Accounts in the directory", BLUE));
        stats.add(statCard("COURSE ASSIGNMENTS", totalAssignmentsValue, "Teacher-course links", TURQUOISE));
        stats.add(statCard("DEPARTMENTS", departmentsValue, "Departments represented", SUCCESS));
        workspace.add(stats, BorderLayout.NORTH);
        JPanel form = buildFormCard();
        JPanel table = buildTableCard();
        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, form, table);
        splitPane.setResizeWeight(0.30);
        splitPane.setDividerSize(8);
        splitPane.setBorder(null);
        splitPane.setBackground(BACKGROUND);
        splitPane.setContinuousLayout(true);
        splitPane.setOneTouchExpandable(true);
        workspace.add(splitPane, BorderLayout.CENTER);
        return workspace;
    }

    private JPanel statCard(String titleText, JLabel value, String caption, Color accent) {
        JPanel card = cardPanel(new BorderLayout(12, 0));
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(15, 18, 15, 18)));
        JPanel marker = new JPanel();
        marker.setBackground(accent);
        marker.setPreferredSize(new Dimension(4, 54));
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel label = new JLabel(titleText);
        label.setForeground(SECONDARY_TEXT);
        label.setFont(new Font("Segoe UI", Font.BOLD, 10));
        value.setForeground(TEXT);
        value.setFont(new Font("Segoe UI", Font.BOLD, 25));
        JLabel detail = new JLabel(caption);
        detail.setForeground(SECONDARY_TEXT);
        detail.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        text.add(label);
        text.add(value);
        text.add(detail);
        JPanel icon = new JPanel(new BorderLayout());
        icon.setBackground(new Color(0xF4F7FB));
        icon.setPreferredSize(new Dimension(42, 42));
        JLabel mark = new JLabel(titleText.startsWith("TOTAL") ? "TC" : titleText.startsWith("COURSE") ? "CR" : "DP",
                SwingConstants.CENTER);
        mark.setForeground(accent);
        mark.setFont(new Font("Segoe UI", Font.BOLD, 12));
        icon.add(mark, BorderLayout.CENTER);
        card.add(marker, BorderLayout.WEST);
        card.add(text, BorderLayout.CENTER);
        card.add(icon, BorderLayout.EAST);
        return card;
    }

    private static JLabel statValue(String value) {
        JLabel label = new JLabel(value);
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    private JPanel buildFormCard() {
        JPanel card = cardPanel(new BorderLayout(0, 14));
        card.setMinimumSize(new Dimension(300, 360));
        card.setPreferredSize(new Dimension(355, 560));
        card.add(sectionHeading("Teacher details", "Create an account or select a teacher to edit"), BorderLayout.NORTH);
        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        int row = 0;
        row = addField(fields, gbc, row, "FULL NAME", nameField, "e.g. Dr. Samir Naguib");
        row = addField(fields, gbc, row, "EMAIL ADDRESS", emailField, "name@university.edu");
        row = addField(fields, gbc, row, "PHONE NUMBER", phoneField, "e.g. +20 100 000 0000");
        row = addField(fields, gbc, row, "DEPARTMENT", departmentField, null);
        row = addField(fields, gbc, row, "USERNAME", usernameField, "Teacher login name");
        addField(fields, gbc, row, "PASSWORD", passwordField,
                "Required for a new account; leave blank to keep the current password");
        JScrollPane scroll = new JScrollPane(fields, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        card.add(scroll, BorderLayout.CENTER);
        JPanel actions = new JPanel(new java.awt.GridLayout(0, 2, 9, 9));
        actions.setOpaque(false);
        actions.add(addButton);
        actions.add(updateButton);
        actions.add(deleteButton);
        actions.add(clearButton);
        actions.add(refreshButton);
        card.add(actions, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildTableCard() {
        JPanel card = cardPanel(new BorderLayout(0, 14));
        JPanel heading = new JPanel(new BorderLayout(0, 15));
        heading.setOpaque(false);
        heading.add(sectionHeading("Teacher directory", "Search, sort and review assigned courses"), BorderLayout.NORTH);
        JPanel searchLine = new JPanel(new BorderLayout(8, 0));
        searchLine.setOpaque(false);
        searchField.setToolTipText("Search by name, email, phone, department or username");
        styleInput(searchField, "Search teacher records");
        searchLine.add(searchField, BorderLayout.CENTER);
        searchButton.setPreferredSize(new Dimension(100, 42));
        clearSearchButton.setPreferredSize(new Dimension(112, 42));
        JPanel searchActions = new JPanel(new java.awt.GridLayout(1, 2, 8, 0));
        searchActions.setOpaque(false);
        searchActions.add(searchButton);
        searchActions.add(clearSearchButton);
        searchLine.add(searchActions, BorderLayout.EAST);
        heading.add(searchLine, BorderLayout.SOUTH);
        card.add(heading, BorderLayout.NORTH);

        configureTable();
        JScrollPane tableScroll = new JScrollPane(teachersTable,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tableScroll.setBorder(BorderFactory.createLineBorder(BORDER));
        tableScroll.getViewport().setBackground(WHITE);
        tableScroll.getVerticalScrollBar().setUnitIncrement(18);
        tableDisplay.setOpaque(true);
        tableDisplay.setBackground(WHITE);
        tableDisplay.add(tableScroll, "table");
        tableDisplay.add(buildEmptyState(), "empty");
        card.add(tableDisplay, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        countLabel.setForeground(SECONDARY_TEXT);
        countLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        JLabel hint = new JLabel("Assigned courses are shown in the last column");
        hint.setForeground(SECONDARY_TEXT);
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        footer.add(countLabel, BorderLayout.WEST);
        footer.add(hint, BorderLayout.EAST);
        card.add(footer, BorderLayout.SOUTH);
        return card;
    }

    private JComponent buildEmptyState() {
        JPanel panel = new JPanel(new java.awt.GridBagLayout());
        panel.setBackground(WHITE);
        panel.setBorder(BorderFactory.createLineBorder(BORDER));
        JPanel message = new JPanel();
        message.setOpaque(false);
        message.setLayout(new BoxLayout(message, BoxLayout.Y_AXIS));
        emptyTitle.setForeground(TEXT);
        emptyTitle.setFont(new Font("Segoe UI", Font.BOLD, 17));
        emptyTitle.setAlignmentX(CENTER_ALIGNMENT);
        emptyMessage.setForeground(SECONDARY_TEXT);
        emptyMessage.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        emptyMessage.setAlignmentX(CENTER_ALIGNMENT);
        message.add(emptyTitle);
        message.add(Box.createVerticalStrut(7));
        message.add(emptyMessage);
        panel.add(message);
        return panel;
    }

    private void configureTable() {
        teachersTable.setRowSorter(sorter);
        teachersTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        teachersTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        teachersTable.setRowHeight(39);
        teachersTable.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        teachersTable.setForeground(TEXT);
        teachersTable.setBackground(WHITE);
        teachersTable.setGridColor(BORDER);
        teachersTable.setShowVerticalLines(false);
        teachersTable.setIntercellSpacing(new Dimension(0, 1));
        teachersTable.setFillsViewportHeight(true);
        teachersTable.setSelectionBackground(BLUE);
        teachersTable.setSelectionForeground(WHITE);
        teachersTable.getTableHeader().setReorderingAllowed(false);
        teachersTable.getTableHeader().setBackground(BACKGROUND);
        teachersTable.getTableHeader().setForeground(DARK_BLUE);
        teachersTable.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        teachersTable.getTableHeader().setPreferredSize(new Dimension(0, 43));
        UiTheme.styleTable(teachersTable);
        javax.swing.table.DefaultTableCellRenderer renderer = new javax.swing.table.DefaultTableCellRenderer() {
            @Override
            public java.awt.Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focused, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                setBackground(selected ? table.getSelectionBackground() : (row % 2 == 0 ? WHITE : BACKGROUND));
                setForeground(selected ? table.getSelectionForeground() : TEXT);
                return this;
            }
        };
        for (int column = 0; column < teachersTable.getColumnCount(); column++) {
            teachersTable.getColumnModel().getColumn(column).setCellRenderer(renderer);
        }
        int[] widths = { 70, 175, 230, 145, 130, 150, 330 };
        for (int index = 0; index < widths.length; index++) {
            teachersTable.getColumnModel().getColumn(index).setPreferredWidth(widths[index]);
            teachersTable.getColumnModel().getColumn(index).setMinWidth(widths[index]);
        }
    }

    private int addField(JPanel panel, GridBagConstraints gbc, int row, String label,
            JComponent input, String placeholder) {
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 6, 0);
        JLabel title = new JLabel(label);
        title.setForeground(SECONDARY_TEXT);
        title.setFont(new Font("Segoe UI", Font.BOLD, 10));
        panel.add(title, gbc);
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 12, 0);
        if (input instanceof JTextField textField) {
            styleInput(textField, placeholder);
        } else {
            input.setFont(new Font("Segoe UI", Font.PLAIN, 13));
            input.setBackground(WHITE);
            input.setForeground(TEXT);
            if (input instanceof JComboBox<?> comboBox) UiTheme.styleComboBox(comboBox);
            input.setPreferredSize(new Dimension(0, 42));
            input.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
                    BorderFactory.createEmptyBorder(8, 11, 8, 11)));
        }
        panel.add(input, gbc);
        return row;
    }

    private JPanel sectionHeading(String titleText, String description) {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(titleText);
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        title.setForeground(DARK_BLUE);
        JLabel hint = new JLabel(description);
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        hint.setForeground(SECONDARY_TEXT);
        hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        panel.add(title);
        panel.add(hint);
        return panel;
    }

    private JPanel cardPanel(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(18, 18, 18, 18)));
        return panel;
    }

    private static void styleInput(JTextField field, String placeholder) {
        field.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        field.setForeground(TEXT);
        field.setCaretColor(BLUE);
        field.setBackground(WHITE);
        UiTheme.styleTextComponent(field);
        field.setPreferredSize(new Dimension(0, 42));
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(8, 11, 8, 11)));
        if (placeholder != null) {
            field.setToolTipText(placeholder);
        }
    }

    private static JButton actionButton(String title, Color background, Color foreground) {
        JButton button = new JButton(title);
        button.setUI(new BasicButtonUI());
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setBackground(background);
        button.setForeground(foreground);
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setFocusPainted(false);
        button.setRolloverEnabled(false);
        button.setBorderPainted(true);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(background.equals(WHITE) ? BORDER : background),
                BorderFactory.createEmptyBorder(9, 13, 9, 13)));
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.setPreferredSize(new Dimension(0, 42));
        button.setMinimumSize(new Dimension(82, 40));
        UiTheme.styleButton(button, background, foreground);
        return button;
    }

    private void wireEvents() {
        addButton.addActionListener(event -> addTeacher());
        updateButton.addActionListener(event -> updateTeacher());
        deleteButton.addActionListener(event -> deleteTeacher());
        clearButton.addActionListener(event -> clearForm(true));
        refreshButton.addActionListener(event -> {
            searchField.setText("");
            searchDebounce.stop();
            loadTeachers(true);
        });
        searchButton.addActionListener(event -> applySearch());
        clearSearchButton.addActionListener(event -> {
            searchField.setText("");
            searchDebounce.stop();
            applySearch();
        });
        searchField.addActionListener(event -> applySearch());
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) { searchDebounce.restart(); }
            @Override
            public void removeUpdate(DocumentEvent event) { searchDebounce.restart(); }
            @Override
            public void changedUpdate(DocumentEvent event) { searchDebounce.restart(); }
        });
        teachersTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showSelectedTeacher();
            }
        });
    }

    private void addTeacher() {
        TeacherInput input = readAndValidateForm(true);
        if (input == null) return;
        runOperation("Add teacher", () -> {
            Teacher teacher = provider.add(input);
            return "Teacher " + teacher.getName() + " was added successfully.";
        });
    }

    private void updateTeacher() {
        if (selectedTeacherId == null) {
            showMessage("Select a teacher from the table before updating.", "No teacher selected",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        TeacherInput input = readAndValidateForm(false);
        if (input == null) return;
        long id = selectedTeacherId;
        runOperation("Update teacher", () -> {
            Teacher teacher = provider.update(id, input);
            return "Teacher " + teacher.getName() + " was updated successfully.";
        });
    }

    private void deleteTeacher() {
        if (selectedTeacherId == null) {
            showMessage("Select a teacher from the table before deleting.", "No teacher selected",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        long id = selectedTeacherId;
        if (JOptionPane.showConfirmDialog(this,
                "Delete the selected teacher account? This cannot be undone.", "Confirm deletion",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) {
            return;
        }
        runOperation("Delete teacher", () -> {
            provider.delete(id);
            return "Teacher account deleted successfully.";
        });
    }

    private TeacherInput readAndValidateForm(boolean requirePassword) {
        String name = nameField.getText().trim();
        String email = emailField.getText().trim();
        String phone = phoneField.getText().trim();
        String department = String.valueOf(departmentField.getSelectedItem()).trim();
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());
        if (name.isEmpty() || email.isEmpty() || phone.isEmpty() || username.isEmpty()
                || (requirePassword && password.isBlank())) {
            showMessage("Complete all required teacher fields before continuing.", "Required information missing",
                    JOptionPane.WARNING_MESSAGE);
            return null;
        }
        if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            showMessage("Enter a valid email address.", "Check the email address", JOptionPane.WARNING_MESSAGE);
            emailField.requestFocusInWindow();
            return null;
        }
        if (!DEPARTMENTS.contains(department)) {
            showMessage("Choose Software or Network as the department.", "Check department",
                    JOptionPane.WARNING_MESSAGE);
            return null;
        }
        return new TeacherInput(name, email, phone, department, username, password);
    }

    private void showSelectedTeacher() {
        int viewRow = teachersTable.getSelectedRow();
        if (viewRow < 0) {
            selectedTeacherId = null;
            return;
        }
        int row = teachersTable.convertRowIndexToModel(viewRow);
        selectedTeacherId = ((Number) tableModel.getValueAt(row, 0)).longValue();
        nameField.setText((String) tableModel.getValueAt(row, 1));
        emailField.setText((String) tableModel.getValueAt(row, 2));
        phoneField.setText((String) tableModel.getValueAt(row, 3));
        departmentField.setSelectedItem(tableModel.getValueAt(row, 4));
        usernameField.setText((String) tableModel.getValueAt(row, 5));
        passwordField.setText("");
    }

    private void clearForm(boolean clearSearch) {
        teachersTable.clearSelection();
        selectedTeacherId = null;
        nameField.setText("");
        emailField.setText("");
        phoneField.setText("");
        departmentField.setSelectedIndex(0);
        usernameField.setText("");
        passwordField.setText("");
        if (clearSearch) searchField.setText("");
        nameField.requestFocusInWindow();
    }

    private void applySearch() {
        searchDebounce.stop();
        int request = ++searchRequest;
        String query = searchField.getText().trim();
        new SwingWorker<List<TeacherRow>, Void>() {
            @Override
            protected List<TeacherRow> doInBackground() throws Exception {
                return query.isEmpty() ? provider.getAll() : provider.search(query);
            }

            @Override
            protected void done() {
                if (request != searchRequest || !isDisplayable()) return;
                try {
                    render(get());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showMessage("The search was interrupted.", "Search failed", JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    showMessage(userFacingError(cause), "Search failed", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void loadTeachers(boolean showSuccess) {
        searchDebounce.stop();
        searchRequest++;
        setBusy(true);
        new SwingWorker<List<TeacherRow>, Void>() {
            @Override
            protected List<TeacherRow> doInBackground() throws Exception {
                return provider.getAll();
            }

            @Override
            protected void done() {
                try {
                    List<TeacherRow> teachers = get();
                    searchRequest++;
                    render(teachers);
                    if (showSuccess) showMessage("Teacher records refreshed.", "Load teachers",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showMessage("Loading teachers was interrupted.", "Load failed", JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    showMessage(userFacingError(cause), "Load failed", JOptionPane.ERROR_MESSAGE);
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    @FunctionalInterface
    private interface TeacherAction {
        String run() throws Exception;
    }

    private void runOperation(String title, TeacherAction action) {
        searchDebounce.stop();
        searchRequest++;
        setBusy(true);
        new SwingWorker<OperationResult, Void>() {
            @Override
            protected OperationResult doInBackground() throws Exception {
                String message = action.run();
                return new OperationResult(provider.getAll(), message);
            }

            @Override
            protected void done() {
                try {
                    OperationResult result = get();
                    searchRequest++;
                    render(result.teachers());
                    showMessage(result.message(), title, JOptionPane.INFORMATION_MESSAGE);
                    clearForm(false);
                    if (!searchField.getText().isBlank()) applySearch();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showMessage("The operation was interrupted.", "Operation failed", JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    showMessage(userFacingError(cause), "Operation failed", JOptionPane.ERROR_MESSAGE);
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private void render(List<TeacherRow> teachers) {
        tableModel.setRowCount(0);
        teachers.stream().sorted(Comparator.comparingLong(TeacherRow::teacherId))
                .forEach(teacher -> tableModel.addRow(new Object[] { teacher.teacherId(), teacher.name(),
                        teacher.email(), teacher.phone(), teacher.department(), teacher.username(),
                        teacher.assignedCourses().isEmpty() ? "No courses assigned"
                                : String.join("; ", teacher.assignedCourses()) }));
        totalTeachersValue.setText(Integer.toString(teachers.size()));
        totalAssignmentsValue.setText(Long.toString(teachers.stream()
                .mapToLong(teacher -> teacher.assignedCourses().size()).sum()));
        departmentsValue.setText(Long.toString(teachers.stream().map(TeacherRow::department).distinct().count()));
        updateEmptyState();
    }

    private void updateEmptyState() {
        int count = tableModel.getRowCount();
        boolean searching = !searchField.getText().isBlank();
        if (count == 0 && searching) {
            emptyTitle.setText("No matching teachers");
            emptyMessage.setText("Try another search term or clear the search.");
        } else {
            emptyTitle.setText("No teacher records yet");
            emptyMessage.setText("Add a teacher to start building the directory.");
        }
        ((java.awt.CardLayout) tableDisplay.getLayout()).show(tableDisplay, count == 0 ? "empty" : "table");
        countLabel.setText(count + (count == 1 ? " teacher record" : " teacher records"));
    }

    private void setBusy(boolean busy) {
        addButton.setEnabled(!busy);
        updateButton.setEnabled(!busy);
        deleteButton.setEnabled(!busy);
        clearButton.setEnabled(!busy);
        refreshButton.setEnabled(!busy);
        searchButton.setEnabled(!busy);
        clearSearchButton.setEnabled(!busy);
        teachersTable.setEnabled(!busy);
    }

    private void showMessage(String message, String title, int type) {
        if (ProtectedSession.closeIfExpired(this, message, title)) return;
        JOptionPane.showMessageDialog(this, message, title, type);
    }

    private static String userFacingError(Throwable failure) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) return "The operation could not be completed.";
        String normalized = message.toLowerCase(Locale.ROOT);
        if (normalized.contains("unique constraint failed: teachers.email")) {
            return "That email address is already assigned to another teacher.";
        }
        if (normalized.contains("unique constraint failed: teachers.username")) {
            return "That username is already assigned to another teacher.";
        }
        if (normalized.contains("foreign key constraint failed")) {
            return "This teacher is assigned to a course or session and cannot be deleted until those links are removed.";
        }
        if (normalized.contains("not null constraint failed: teachers.")) {
            return "Complete all required teacher fields before saving.";
        }
        return message;
    }

    record TeacherInput(String name, String email, String phone, String department, String username, String password) {
    }

    record TeacherRow(long teacherId, String name, String email, String phone, String department, String username,
            List<String> assignedCourses) {
    }

    record OperationResult(List<TeacherRow> teachers, String message) {
    }

    interface TeacherProvider {
        List<TeacherRow> getAll() throws Exception;
        List<TeacherRow> search(String keyword) throws Exception;
        Teacher add(TeacherInput input) throws Exception;
        Teacher update(long teacherId, TeacherInput input) throws Exception;
        void delete(long teacherId) throws Exception;
    }

    static final class SQLiteTeacherProvider implements TeacherProvider {
        private final AdminAuthenticator authenticator;
        private final AuthenticatedUser user;
        private final TeacherDAO teacherDAO;
        private final CourseDAO courseDAO;

        SQLiteTeacherProvider(AdminAuthenticator authenticator, AuthenticatedUser user,
                TeacherDAO teacherDAO, CourseDAO courseDAO) {
            requireAdminSession(authenticator, user);
            this.authenticator = authenticator;
            this.user = user;
            this.teacherDAO = java.util.Objects.requireNonNull(teacherDAO, "teacherDAO must not be null");
            this.courseDAO = java.util.Objects.requireNonNull(courseDAO, "courseDAO must not be null");
        }

        @Override
        public List<TeacherRow> getAll() throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> map(teacherDAO.getAllTeachers()));
        }

        @Override
        public List<TeacherRow> search(String keyword) throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> map(teacherDAO.searchTeachers(keyword)));
        }

        private List<TeacherRow> map(List<Teacher> teachers) throws SQLException {
            java.util.ArrayList<TeacherRow> rows = new java.util.ArrayList<>(teachers.size());
            for (Teacher teacher : teachers) {
                List<String> courseNames = courseDAO.getCoursesForTeacher(teacher.getTeacherId()).stream()
                        .map(TeachersFrame::courseLabel).toList();
                rows.add(new TeacherRow(teacher.getTeacherId(), teacher.getName(), teacher.getEmail(),
                        teacher.getPhone(), teacher.getDepartment(), teacher.getUsername(), courseNames));
            }
            return List.copyOf(rows);
        }

        @Override
        public Teacher add(TeacherInput input) throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> {
                Teacher teacher = toModel(0, input);
                teacherDAO.addTeacher(teacher);
                return teacher;
            });
        }

        @Override
        public Teacher update(long teacherId, TeacherInput input) throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> {
                Teacher teacher = toModel(teacherId, input);
                teacherDAO.updateTeacher(teacher);
                return teacher;
            });
        }

        @Override
        public void delete(long teacherId) throws SQLException {
            ProtectedSession.execute(authenticator, user, () -> {
                teacherDAO.deleteTeacher(teacherId);
                return null;
            });
        }
    }

    private static Teacher toModel(long teacherId, TeacherInput input) {
        return new Teacher(teacherId, input.name(), input.email(), input.phone(), input.department(),
                input.username(), input.password());
    }

    private static String courseLabel(Course course) {
        return course.getCourseCode() + " — " + course.getCourseName();
    }
}
