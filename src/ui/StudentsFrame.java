package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import database.StudentDAO;
import java.sql.SQLException;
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
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.Timer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;

/**
 * Student management screen backed by the SQLite student table.
 */
@SuppressWarnings("serial")
public final class StudentsFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    // Official project palette: all dashboard colors are drawn from this set.
    private static final Color NAVY = new Color(0x102A43);
    private static final Color BLUE = new Color(0x2563EB);
    private static final Color DARK_BLUE = new Color(0x173B67);
    private static final Color TURQUOISE = new Color(0x18A6A6);
    private static final Color CANVAS = new Color(0xF4F7FB);
    private static final Color WHITE = new Color(0xFFFFFF);
    private static final Color TEXT = new Color(0x1E293B);
    private static final Color MUTED = new Color(0x64748B);
    private static final Color BORDER = new Color(0xE2E8F0);
    private static final Color SUCCESS = new Color(0x16A34A);
    private static final Color DANGER = new Color(0xDC2626);
    private static final Color WARNING = new Color(0xD97706);
    private static final Color COMPLETED = new Color(0xDCFCE7);
    private static final Color STRIPE = CANVAS;

    private final StudentDataProvider dataProvider;
    private final DefaultTableModel tableModel;
    private final JTable studentsTable;
    private final TableRowSorter<DefaultTableModel> sorter;

    private final JTextField nameField = new JTextField();
    private final JTextField emailField = new JTextField();
    private final JTextField phoneField = new JTextField();
    private final JComboBox<String> departmentField = new JComboBox<>(new String[] {
            "Software", "Network"
    });
    private final JTextField enrollmentYearField = new JTextField();
    private final JTextField searchField = new JTextField();
    private final JButton addButton = actionButton("Add student", BLUE, WHITE);
    private final JButton updateButton = actionButton("Update", DARK_BLUE, WHITE);
    private final JButton deleteButton = actionButton("Delete", DANGER, WHITE);
    private final JButton clearButton = actionButton("Clear form", WHITE, NAVY);
    private final JButton searchButton = actionButton("Search", BLUE, WHITE);
    private final JButton clearSearchButton = actionButton("Clear search", WHITE, NAVY);
    private final JPanel tableDisplay = new JPanel(new java.awt.CardLayout());
    private final JLabel emptyTitle = new JLabel("No student records yet", SwingConstants.CENTER);
    private final JLabel emptyMessage = new JLabel("Add a student to start building your directory.",
            SwingConstants.CENTER);
    private JLabel countLabel;
    private JLabel totalStudentsValue;
    private JLabel departmentCountValue;
    private JLabel latestEnrollmentValue;
    private Long selectedStudentId;
    private int searchRequest;
    private final Timer searchDebounce = new Timer(300, event -> applySearch());
    private List<Student> allStudents = List.of();

    /** Opens student management only for an active Admin session. */
    public StudentsFrame(AdminAuthenticator authenticator, AuthenticatedUser authenticatedUser) {
        super("Student Management");
        requireAdminSession(authenticator, authenticatedUser);
        this.dataProvider = new SQLiteStudentDataProvider(authenticator, authenticatedUser, new StudentDAO());
        this.tableModel = new DefaultTableModel(
                new Object[] { "ID", "Name", "Email", "Phone", "Department", "Year" }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.studentsTable = new JTable(tableModel);
        this.sorter = new TableRowSorter<>(tableModel);

        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1080, 720));
        setSize(1360, 860);
        setLocationRelativeTo(null);
        getContentPane().setBackground(CANVAS);
        setLayout(new BorderLayout(0, 0));

        add(buildHeader(), BorderLayout.NORTH);
        add(buildWorkspace(), BorderLayout.CENTER);
        wireEvents();
        searchDebounce.setRepeats(false);
        setBusy(true);
        loadStudents(false);
    }

    /** Shared authorization guard for the frame and headless access tests. */
    static void requireAdminSession(AdminAuthenticator authenticator, AuthenticatedUser user) {
        ProtectedSession.requireActive(authenticator, user);
        if (user.role() != Role.ADMIN) {
            throw new SecurityException("Student management is available to authenticated Admin users only.");
        }
    }

    static boolean isAuthorizedForStudentManagement(AdminAuthenticator authenticator, AuthenticatedUser user) {
        try {
            requireAdminSession(authenticator, user);
            return true;
        } catch (SecurityException exception) {
            return false;
        }
    }

    static List<String> allowedDepartments() {
        return List.of("Software", "Network");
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
        JLabel title = new JLabel("Student Management");
        title.setForeground(WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 28));
        title.setBorder(BorderFactory.createEmptyBorder(5, 0, 3, 0));
        JLabel subtitle = new JLabel("Manage student records and course enrollment");
        subtitle.setForeground(WHITE);
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        titleGroup.add(eyebrow);
        titleGroup.add(title);
        titleGroup.add(subtitle);

        JPanel badge = new JPanel(new BorderLayout(0, 3));
        badge.setBackground(NAVY);
        badge.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TURQUOISE),
                BorderFactory.createEmptyBorder(10, 16, 10, 16)));
        JLabel badgeTitle = new JLabel("STUDENT DIRECTORY", SwingConstants.CENTER);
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
        workspace.setBackground(CANVAS);
        workspace.setBorder(BorderFactory.createEmptyBorder(22, 26, 24, 26));
        workspace.add(buildStatistics(), BorderLayout.NORTH);

        JPanel formCard = buildFormCard();
        JPanel tableCard = buildTableCard();
        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, formCard, tableCard);
        splitPane.setResizeWeight(0.30);
        splitPane.setDividerSize(8);
        splitPane.setBorder(null);
        splitPane.setBackground(CANVAS);
        splitPane.setContinuousLayout(true);
        splitPane.setOneTouchExpandable(true);
        workspace.add(splitPane, BorderLayout.CENTER);
        return workspace;
    }

    private JComponent buildStatistics() {
        JPanel stats = new JPanel(new java.awt.GridLayout(1, 3, 14, 0));
        stats.setOpaque(false);
        totalStudentsValue = statValueLabel("0");
        departmentCountValue = statValueLabel("0");
        latestEnrollmentValue = statValueLabel("-");
        stats.add(statCard("TOTAL STUDENTS", totalStudentsValue, "Records in the directory", BLUE, CANVAS));
        stats.add(statCard("DEPARTMENTS", departmentCountValue, "Departments represented", SUCCESS, COMPLETED));
        stats.add(
                statCard("LATEST ENROLLMENT", latestEnrollmentValue, "Most recent enrollment year", TURQUOISE, CANVAS));
        return stats;
    }

    private JPanel statCard(String titleText, JLabel value, String caption, Color accent, Color tint) {
        JPanel card = cardPanel(new BorderLayout(12, 0));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(15, 18, 15, 18)));
        JPanel marker = new JPanel();
        marker.setBackground(accent);
        marker.setPreferredSize(new Dimension(4, 54));
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel label = new JLabel(titleText);
        label.setForeground(MUTED);
        label.setFont(new Font("Segoe UI", Font.BOLD, 10));
        value.setForeground(TEXT);
        value.setFont(new Font("Segoe UI", Font.BOLD, 25));
        JLabel detail = new JLabel(caption);
        detail.setForeground(MUTED);
        detail.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        text.add(label);
        text.add(value);
        text.add(detail);
        JPanel iconTile = new JPanel();
        iconTile.setBackground(tint);
        iconTile.setPreferredSize(new Dimension(42, 42));
        JLabel iconMark = new JLabel(titleText.startsWith("TOTAL") ? "ST"
                : titleText.startsWith("DEPARTMENTS") ? "DP" : "YR", SwingConstants.CENTER);
        iconMark.setForeground(accent);
        iconMark.setFont(new Font("Segoe UI", Font.BOLD, 12));
        iconTile.setLayout(new BorderLayout());
        iconTile.add(iconMark, BorderLayout.CENTER);
        card.add(marker, BorderLayout.WEST);
        card.add(text, BorderLayout.CENTER);
        card.add(iconTile, BorderLayout.EAST);
        return card;
    }

    private JLabel statValueLabel(String value) {
        JLabel label = new JLabel(value);
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    private JPanel buildFormCard() {
        JPanel card = cardPanel(new BorderLayout(0, 14));
        card.setMinimumSize(new Dimension(300, 360));
        card.setPreferredSize(new Dimension(355, 560));
        card.add(sectionHeading("Student details", "Create a record or select a student to edit"), BorderLayout.NORTH);

        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        int row = 0;
        row = addField(fields, gbc, row, "FULL NAME", nameField, "e.g. Maya Hassan");
        row = addField(fields, gbc, row, "EMAIL ADDRESS", emailField, "name@university.edu");
        row = addField(fields, gbc, row, "PHONE NUMBER", phoneField, "e.g. +20 100 000 0000");
        row = addField(fields, gbc, row, "DEPARTMENT", departmentField, null);
        row = addField(fields, gbc, row, "ENROLLMENT YEAR", enrollmentYearField, "e.g. 2024");

        JScrollPane fieldScroll = new JScrollPane(fields,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        fieldScroll.setBorder(null);
        fieldScroll.setOpaque(false);
        fieldScroll.getViewport().setOpaque(false);
        fieldScroll.getVerticalScrollBar().setUnitIncrement(16);
        styleScrollBar(fieldScroll.getVerticalScrollBar());
        card.add(fieldScroll, BorderLayout.CENTER);

        JPanel actions = new JPanel(new java.awt.GridLayout(0, 2, 9, 9));
        actions.setOpaque(false);
        actions.add(addButton);
        actions.add(updateButton);
        actions.add(deleteButton);
        actions.add(clearButton);
        card.add(actions, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildTableCard() {
        JPanel card = cardPanel(new BorderLayout(0, 14));
        JPanel headingAndSearch = new JPanel(new BorderLayout(0, 15));
        headingAndSearch.setOpaque(false);
        headingAndSearch.add(sectionHeading("Student directory", "Search, sort and select a record to manage"),
                BorderLayout.NORTH);

        JPanel searchLine = new JPanel(new BorderLayout(8, 0));
        searchLine.setOpaque(false);
        searchField.setToolTipText("Search visible student information");
        styleInput(searchField, "Search by name, email, department or phone");
        searchField.putClientProperty("JTextField.placeholderText", "Search by name, email, department or phone");
        searchLine.add(searchField, BorderLayout.CENTER);
        searchButton.setPreferredSize(new Dimension(100, 42));
        clearSearchButton.setPreferredSize(new Dimension(112, 42));
        JPanel searchActions = new JPanel(new java.awt.GridLayout(1, 2, 8, 0));
        searchActions.setOpaque(false);
        searchActions.add(searchButton);
        searchActions.add(clearSearchButton);
        searchLine.add(searchActions, BorderLayout.EAST);
        headingAndSearch.add(searchLine, BorderLayout.SOUTH);
        card.add(headingAndSearch, BorderLayout.NORTH);

        configureTable();
        JScrollPane tableScroll = new JScrollPane(studentsTable,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tableScroll.setBorder(BorderFactory.createLineBorder(BORDER));
        tableScroll.getViewport().setBackground(WHITE);
        tableScroll.setBackground(WHITE);
        tableScroll.getVerticalScrollBar().setUnitIncrement(18);
        tableScroll.getHorizontalScrollBar().setUnitIncrement(24);
        styleScrollBar(tableScroll.getVerticalScrollBar());
        styleScrollBar(tableScroll.getHorizontalScrollBar());
        tableDisplay.setOpaque(true);
        tableDisplay.setBackground(WHITE);
        tableDisplay.add(tableScroll, "table");
        tableDisplay.add(buildEmptyState(), "empty");
        card.add(tableDisplay, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        countLabel = new JLabel("Loading student records...");
        countLabel.setForeground(MUTED);
        countLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        JLabel scrollHint = new JLabel("Scroll horizontally to view all columns");
        scrollHint.setForeground(MUTED);
        scrollHint.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        footer.add(countLabel, BorderLayout.WEST);
        footer.add(scrollHint, BorderLayout.EAST);
        card.add(footer, BorderLayout.SOUTH);
        return card;
    }

    private JComponent buildEmptyState() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(WHITE);
        panel.setBorder(BorderFactory.createLineBorder(BORDER));
        JPanel message = new JPanel();
        message.setOpaque(false);
        message.setLayout(new BoxLayout(message, BoxLayout.Y_AXIS));
        emptyTitle.setForeground(TEXT);
        emptyTitle.setFont(new Font("Segoe UI", Font.BOLD, 17));
        emptyTitle.setAlignmentX(CENTER_ALIGNMENT);
        emptyMessage.setForeground(MUTED);
        emptyMessage.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        emptyMessage.setAlignmentX(CENTER_ALIGNMENT);
        message.add(emptyTitle);
        message.add(Box.createVerticalStrut(7));
        message.add(emptyMessage);
        panel.add(message);
        return panel;
    }

    private void configureTable() {
        studentsTable.setRowSorter(sorter);
        studentsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        studentsTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        studentsTable.setRowHeight(39);
        studentsTable.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        studentsTable.setForeground(TEXT);
        studentsTable.setBackground(WHITE);
        studentsTable.setGridColor(BORDER);
        studentsTable.setShowVerticalLines(false);
        studentsTable.setShowHorizontalLines(true);
        studentsTable.setIntercellSpacing(new Dimension(0, 1));
        studentsTable.setFillsViewportHeight(true);
        studentsTable.setSelectionBackground(BLUE);
        studentsTable.setSelectionForeground(WHITE);
        studentsTable.getTableHeader().setReorderingAllowed(false);
        studentsTable.getTableHeader().setBackground(CANVAS);
        studentsTable.getTableHeader().setForeground(DARK_BLUE);
        studentsTable.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        studentsTable.getTableHeader().setPreferredSize(new Dimension(0, 43));
        studentsTable.getTableHeader().setOpaque(true);
        UiTheme.styleTable(studentsTable);

        javax.swing.table.DefaultTableCellRenderer bodyRenderer = new javax.swing.table.DefaultTableCellRenderer() {
            @Override
            public java.awt.Component getTableCellRendererComponent(JTable table, Object value,
                    boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                if (isSelected) {
                    setBackground(table.getSelectionBackground());
                    setForeground(table.getSelectionForeground());
                } else {
                    setBackground(row % 2 == 0 ? WHITE : STRIPE);
                    setForeground(TEXT);
                }
                return this;
            }
        };
        for (int column = 0; column < studentsTable.getColumnCount(); column++) {
            studentsTable.getColumnModel().getColumn(column).setCellRenderer(bodyRenderer);
        }

        int[] widths = { 72, 190, 260, 155, 210, 92 };
        for (int i = 0; i < widths.length; i++) {
            studentsTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            studentsTable.getColumnModel().getColumn(i).setMinWidth(widths[i]);
        }
    }

    private int addField(JPanel panel, GridBagConstraints gbc, int row, String label,
            JComponent input, String placeholder) {
        gbc.gridy = row++;
        gbc.insets = new Insets(0, 0, 6, 0);
        JLabel fieldLabel = new JLabel(label.toUpperCase(java.util.Locale.ROOT));
        fieldLabel.setFont(new Font("Segoe UI", Font.BOLD, 10));
        fieldLabel.setForeground(MUTED);
        panel.add(fieldLabel, gbc);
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
            input.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(8, 11, 8, 11)));
            if (placeholder != null)
                input.setToolTipText(placeholder);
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
        hint.setForeground(MUTED);
        hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        panel.add(title);
        panel.add(hint);
        return panel;
    }

    private JPanel cardPanel(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(18, 18, 18, 18)));
        return panel;
    }

    private static void styleInput(JTextField field, String placeholder) {
        field.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        field.setForeground(TEXT);
        field.setCaretColor(BLUE);
        field.setBackground(WHITE);
        UiTheme.styleTextComponent(field);
        field.setPreferredSize(new Dimension(0, 42));
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(8, 11, 8, 11)));
        if (placeholder != null) {
            field.setToolTipText(placeholder);
        }
    }

    private static JButton actionButton(String text, Color background, Color foreground) {
        PaletteButton button = new PaletteButton(text);
        // BasicButtonUI and custom text painting prevent Look and Feel state colors
        // from replacing the explicitly assigned palette colors.
        button.setUI(new BasicButtonUI());
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setBackground(background);
        button.setForeground(foreground);
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setHorizontalAlignment(SwingConstants.CENTER);
        button.setVerticalAlignment(SwingConstants.CENTER);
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

    /** Paints button text with its assigned foreground in every model state. */
    private static final class PaletteButton extends JButton {
        private PaletteButton(String text) {
            super(text);
        }

        @Override
        protected void paintComponent(java.awt.Graphics graphics) {
            java.awt.Graphics2D copy = (java.awt.Graphics2D) graphics.create();
            copy.setColor(getBackground());
            copy.fillRect(0, 0, getWidth(), getHeight());
            copy.setFont(getFont());
            copy.setColor(getForeground());
            java.awt.FontMetrics metrics = copy.getFontMetrics();
            String text = getText();
            int x = (getWidth() - metrics.stringWidth(text)) / 2;
            int y = (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent();
            copy.drawString(text, x, y);
            copy.dispose();
        }
    }

    /**
     * Applies a quiet, slim thumb while retaining normal Swing scrollbar behavior.
     */
    private static void styleScrollBar(JScrollBar bar) {
        bar.setUnitIncrement(16);
        bar.setBackground(CANVAS);
        bar.setBorder(null);
        bar.setUI(new BasicScrollBarUI() {
            @Override
            protected void paintTrack(java.awt.Graphics graphics, JComponent component,
                    java.awt.Rectangle bounds) {
                graphics.setColor(CANVAS);
                graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }

            @Override
            protected void paintThumb(java.awt.Graphics graphics, JComponent component,
                    java.awt.Rectangle bounds) {
                if (bounds.isEmpty() || !scrollbar.isEnabled())
                    return;
                graphics.setColor(isDragging ? BLUE : TURQUOISE);
                if (scrollbar.getOrientation() == JScrollBar.VERTICAL) {
                    graphics.fillRoundRect(bounds.x + 3, bounds.y + 2, Math.max(4, bounds.width - 6),
                            Math.max(8, bounds.height - 4), 8, 8);
                } else {
                    graphics.fillRoundRect(bounds.x + 2, bounds.y + 3, Math.max(8, bounds.width - 4),
                            Math.max(4, bounds.height - 6), 8, 8);
                }
            }

            @Override
            protected JButton createDecreaseButton(int orientation) {
                return scrollbarButton();
            }

            @Override
            protected JButton createIncreaseButton(int orientation) {
                return scrollbarButton();
            }
        });
        bar.setPreferredSize(bar.getOrientation() == JScrollBar.VERTICAL
                ? new Dimension(13, 0)
                : new Dimension(0, 13));
    }

    private static JButton scrollbarButton() {
        JButton button = new JButton();
        button.setPreferredSize(new Dimension(0, 0));
        button.setMinimumSize(new Dimension(0, 0));
        button.setMaximumSize(new Dimension(0, 0));
        button.setFocusable(false);
        return button;
    }

    private void wireEvents() {
        addButton.addActionListener(event -> addStudent());
        updateButton.addActionListener(event -> updateStudent());
        deleteButton.addActionListener(event -> deleteStudent());
        clearButton.addActionListener(event -> clearForm(true));
        searchButton.addActionListener(event -> applySearch());
        clearSearchButton.addActionListener(event -> {
            searchField.setText("");
            searchDebounce.stop();
            applySearch();
        });
        searchField.addActionListener(event -> applySearch());
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                searchDebounce.restart();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                searchDebounce.restart();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                searchDebounce.restart();
            }
        });
        studentsTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showSelectedStudent();
            }
        });
    }

    private void addStudent() {
        StudentInput input = readAndValidateForm();
        if (input == null)
            return;
        runProviderTask("Add student", () -> {
            Student student = dataProvider.add(input);
            return "Student " + student.name() + " was added successfully.";
        }, true);
    }

    private void updateStudent() {
        if (selectedStudentId == null) {
            showMessage("Select a student from the table before updating.", "No student selected",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        StudentInput input = readAndValidateForm();
        if (input == null)
            return;
        long id = selectedStudentId;
        runProviderTask("Update student", () -> {
            Student student = dataProvider.update(id, input);
            return "Student " + student.name() + " was updated successfully.";
        }, true);
    }

    private void deleteStudent() {
        if (selectedStudentId == null) {
            showMessage("Select a student from the table before deleting.", "No student selected",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        long id = selectedStudentId;
        int choice = JOptionPane.showConfirmDialog(this, "Delete the selected student record?",
                "Confirm deletion", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION)
            return;
        runProviderTask("Delete student", () -> {
            dataProvider.delete(id);
            return "Student record deleted successfully.";
        }, true);
    }

    private StudentInput readAndValidateForm() {
        String name = nameField.getText().trim();
        String email = emailField.getText().trim();
        String phone = phoneField.getText().trim();
        String department = String.valueOf(departmentField.getSelectedItem()).trim();
        String yearText = enrollmentYearField.getText().trim();
        if (name.isEmpty() || email.isEmpty() || phone.isEmpty() || department.isEmpty() || yearText.isEmpty()) {
            showMessage("Complete all required student fields before continuing.", "Required information missing",
                    JOptionPane.WARNING_MESSAGE);
            return null;
        }
        if (!allowedDepartments().contains(department)) {
            showMessage("Choose Software or Network as the department.", "Check department", JOptionPane.WARNING_MESSAGE);
            return null;
        }
        if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            showMessage("Enter a valid email address.", "Check the email address", JOptionPane.WARNING_MESSAGE);
            emailField.requestFocusInWindow();
            return null;
        }
        final int year;
        try {
            year = Integer.parseInt(yearText);
            if (year < 1900 || year > 2200) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            showMessage("Enrollment year must be a valid year between 1900 and 2200.", "Check enrollment year",
                    JOptionPane.WARNING_MESSAGE);
            enrollmentYearField.requestFocusInWindow();
            return null;
        }
        return new StudentInput(name, email, phone, department, year);
    }

    private void showSelectedStudent() {
        int viewRow = studentsTable.getSelectedRow();
        if (viewRow < 0) {
            selectedStudentId = null;
            return;
        }
        int row = studentsTable.convertRowIndexToModel(viewRow);
        selectedStudentId = ((Number) tableModel.getValueAt(row, 0)).longValue();
        nameField.setText((String) tableModel.getValueAt(row, 1));
        emailField.setText((String) tableModel.getValueAt(row, 2));
        phoneField.setText((String) tableModel.getValueAt(row, 3));
        departmentField.setSelectedItem(tableModel.getValueAt(row, 4));
        enrollmentYearField.setText(String.valueOf(tableModel.getValueAt(row, 5)));
    }

    private void clearForm(boolean clearSearch) {
        studentsTable.clearSelection();
        selectedStudentId = null;
        nameField.setText("");
        emailField.setText("");
        phoneField.setText("");
        departmentField.setSelectedIndex(0);
        enrollmentYearField.setText("");
        if (clearSearch)
            searchField.setText("");
        nameField.requestFocusInWindow();
    }

    private void applySearch() {
        searchDebounce.stop();
        String query = searchField.getText().trim();
        int request = ++searchRequest;
        new SwingWorker<List<Student>, Void>() {
            @Override
            protected List<Student> doInBackground() throws Exception {
                return query.isEmpty() ? dataProvider.getAll() : dataProvider.search(query);
            }

            @Override
            protected void done() {
                if (request != searchRequest || !isDisplayable()) {
                    return;
                }
                try {
                    List<Student> results = get();
                    if (query.isEmpty()) {
                        allStudents = List.copyOf(results);
                        updateStatistics(allStudents);
                    }
                    populateTable(results, false);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showMessage("The search was interrupted.", "Search failed", JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    showMessage(userFacingError(cause, "Student search could not be completed."),
                            "Search failed", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void loadStudents(boolean showSuccess) {
        runProviderTask("Load students", () -> {
            List<Student> students = dataProvider.getAll();
            return new ProviderResult(students, showSuccess ? "Student records refreshed." : null);
        }, false);
    }

    private void runProviderTask(String taskName, ProviderCall call, boolean reloadAfter) {
        searchDebounce.stop();
        searchRequest++;
        setBusy(true);
        new SwingWorker<Object, Void>() {
            @Override
            protected Object doInBackground() throws Exception {
                Object result = call.run();
                if (reloadAfter && result instanceof String message) {
                    return new ProviderResult(dataProvider.getAll(), message);
                }
                return result;
            }

            @Override
            protected void done() {
                try {
                    Object result = get();
                    if (result instanceof ProviderResult providerResult) {
                        // Discard any search that began while this write was in flight.
                        searchRequest++;
                        allStudents = List.copyOf(providerResult.students());
                        populateTable(allStudents, true);
                        if (providerResult.message() != null) {
                            showMessage(providerResult.message(), taskName, JOptionPane.INFORMATION_MESSAGE);
                            if (reloadAfter)
                                clearForm(false);
                        }
                        if (reloadAfter && !searchField.getText().isBlank()) {
                            applySearch();
                        }
                    } else if (result instanceof String message) {
                        showMessage(message, taskName, JOptionPane.INFORMATION_MESSAGE);
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showMessage("The operation was interrupted.", "Operation failed", JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException | RuntimeException exception) {
                    Throwable cause = exception instanceof ExecutionException && exception.getCause() != null
                            ? exception.getCause()
                            : exception;
                    showMessage(userFacingError(cause, "The operation could not be completed."),
                            "Operation failed", JOptionPane.ERROR_MESSAGE);
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private void populateTable(List<Student> students, boolean refreshStatistics) {
        tableModel.setRowCount(0);
        students.stream().sorted(Comparator.comparingLong(Student::studentId))
                .forEach(student -> tableModel
                        .addRow(new Object[] { student.studentId(), student.name(), student.email(), student.phone(),
                                student.department(), student.enrollmentYear() }));
        if (refreshStatistics) {
            allStudents = List.copyOf(students);
            updateStatistics(allStudents);
        }
        updateCountLabel();
    }

    private void updateStatistics(List<Student> students) {
        totalStudentsValue.setText(String.valueOf(students.size()));
        long departments = students.stream().map(Student::department).distinct().count();
        departmentCountValue.setText(String.valueOf(departments));
        int latestYear = students.stream().mapToInt(Student::enrollmentYear).max().orElse(0);
        latestEnrollmentValue.setText(latestYear == 0 ? "-" : String.valueOf(latestYear));
    }

    private void updateCountLabel() {
        if (countLabel == null)
            return;
        int visible = studentsTable.getRowCount();
        int total = tableModel.getRowCount();
        if (total == 0 && searchField.getText().isBlank()) {
            emptyTitle.setText("No student records yet");
            emptyMessage.setText("Add a student to start building your directory.");
        } else if (visible == 0) {
            emptyTitle.setText("No matching students");
            emptyMessage.setText("Try another search term or clear the search.");
        }
        if (visible == 0) {
            ((java.awt.CardLayout) tableDisplay.getLayout()).show(tableDisplay, "empty");
        } else {
            ((java.awt.CardLayout) tableDisplay.getLayout()).show(tableDisplay, "table");
        }
        countLabel.setText(visible == total
                ? total + (total == 1 ? " student record" : " student records")
                : visible + " of " + total + " student records");
    }

    private void setBusy(boolean busy) {
        addButton.setEnabled(!busy);
        updateButton.setEnabled(!busy);
        deleteButton.setEnabled(!busy);
        clearButton.setEnabled(!busy);
        searchButton.setEnabled(!busy);
        clearSearchButton.setEnabled(!busy);
        studentsTable.setEnabled(!busy);
        if (countLabel != null && busy && tableModel.getRowCount() == 0) {
            countLabel.setText("Loading student records...");
        }
    }

    private void showMessage(String message, String title, int type) {
        if (ProtectedSession.closeIfExpired(this, message, title)) return;
        JOptionPane.showMessageDialog(this, message, title, type);
    }

    private static String userFacingError(Throwable failure, String fallback) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) {
            return fallback;
        }
        String normalized = message.toLowerCase(java.util.Locale.ROOT);
        if (normalized.contains("unique constraint failed: students.email")) {
            return "That email address is already assigned to another student.";
        }
                if (normalized.contains("not null constraint failed: students.")) {
            return "Complete all required student fields before saving.";
        }
        if (normalized.contains("foreign key constraint failed")) {
            return "This student is linked to other records and cannot be deleted yet.";
        }
        return message;
    }

    @FunctionalInterface
    private interface ProviderCall {
        Object run() throws Exception;
    }

    private record ProviderResult(List<Student> students, String message) {
    }

    /**
     * Temporary integration contract; replace or adapt this provider when the
     * database layer is ready.
     */
    interface StudentDataProvider {
        List<Student> getAll() throws Exception;

        List<Student> search(String keyword) throws Exception;

        Student add(StudentInput student) throws Exception;

        Student update(long studentId, StudentInput student) throws Exception;

        void delete(long studentId) throws Exception;
    }

    record Student(long studentId, String name, String email, String phone, String department, int enrollmentYear) { }

    record StudentInput(String name, String email, String phone, String department, int enrollmentYear) { }

    /** Database-backed provider; safe to exercise without constructing a JFrame. */
    static final class SQLiteStudentDataProvider implements StudentDataProvider {
        private final AdminAuthenticator authenticator;
        private final AuthenticatedUser user;
        private final StudentDAO studentDAO;

        SQLiteStudentDataProvider(AdminAuthenticator authenticator, AuthenticatedUser user, StudentDAO studentDAO) {
            requireAdminSession(authenticator, user);
            this.authenticator = authenticator;
            this.user = user;
            this.studentDAO = java.util.Objects.requireNonNull(studentDAO, "studentDAO must not be null");
        }

        @Override
        public List<Student> getAll() throws SQLException {
            return ProtectedSession.execute(authenticator, user,
                    () -> studentDAO.getAllStudents().stream().map(StudentsFrame::fromModel).toList());
        }

        @Override
        public List<Student> search(String keyword) throws SQLException {
            return ProtectedSession.execute(authenticator, user,
                    () -> studentDAO.searchStudents(keyword).stream().map(StudentsFrame::fromModel).toList());
        }

        @Override
        public Student add(StudentInput input) throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> {
                models.Student student = toModel(input, 0);
                studentDAO.addStudent(student);
                return fromModel(student);
            });
        }

        @Override
        public Student update(long studentId, StudentInput input) throws SQLException {
            return ProtectedSession.execute(authenticator, user, () -> {
                models.Student student = toModel(input, studentId);
                studentDAO.updateStudent(student);
                return fromModel(student);
            });
        }

        @Override
        public void delete(long studentId) throws SQLException {
            ProtectedSession.execute(authenticator, user, () -> {
                studentDAO.deleteStudent(studentId);
                return null;
            });
        }
    }

    private static models.Student toModel(StudentInput input, long studentId) {
        return new models.Student(studentId, input.name(), input.email(), input.phone(), input.department(),
                input.enrollmentYear());
    }

    private static Student fromModel(models.Student student) {
        return new Student(student.getStudentId(), student.getName(), student.getEmail(), student.getPhone(),
                student.getDepartment(), student.getEnrollmentYear());
    }

    /** Standalone launch returns to the regular authenticated login flow. */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Retain Swing's default look and feel when the platform theme is unavailable.
            }
            new LoginFrame(new AdminAuthenticator()).setVisible(true);
        });
    }
}
