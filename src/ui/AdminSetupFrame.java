package ui;

import database.AdminDAO;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.sql.SQLException;
import java.util.Arrays;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;

/** Required first-launch form for creating the initial database Admin account. */
@SuppressWarnings("serial")
public final class AdminSetupFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    private static final Color NAVY = new Color(0x102A43);
    private static final Color BLUE = new Color(0x2563EB);
    private static final Color TURQUOISE = new Color(0x18A6A6);
    private static final Color BACKGROUND = new Color(0xF4F7FB);
    private static final Color WHITE = new Color(0xFFFFFF);
    private static final Color TEXT = new Color(0x1E293B);
    private static final Color MUTED = new Color(0x64748B);
    private static final Color ERROR = new Color(0xB42318);

    private final AdminDAO adminDAO;
    private final JTextField usernameField = new JTextField();
    private final JPasswordField passwordField = new JPasswordField();
    private final JPasswordField confirmationField = new JPasswordField();
    private final JButton createButton = new JButton("Create Admin Account");
    private final JLabel statusLabel = new JLabel(" ", SwingConstants.CENTER);

    public AdminSetupFrame() {
        this(new AdminDAO());
    }

    AdminSetupFrame(AdminDAO adminDAO) {
        super("Student Attendance System | Create Admin Account");
        this.adminDAO = adminDAO;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(460, 600));
        setSize(520, 660);
        setLocationRelativeTo(null);
        setContentPane(buildContent());
        createButton.addActionListener(event -> createAdmin());
        confirmationField.addActionListener(event -> createAdmin());
    }

    private JPanel buildContent() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BACKGROUND);

        JPanel heading = new JPanel();
        heading.setBackground(NAVY);
        heading.setBorder(BorderFactory.createEmptyBorder(34, 42, 30, 42));
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        JLabel eyebrow = new JLabel("UNIVERSITY ATTENDANCE PORTAL");
        eyebrow.setForeground(TURQUOISE);
        eyebrow.setFont(new Font("Segoe UI", Font.BOLD, 11));
        JLabel title = new JLabel("Create Admin Account");
        title.setForeground(WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 28));
        title.setBorder(BorderFactory.createEmptyBorder(8, 0, 4, 0));
        JLabel subtitle = new JLabel("Set up the first account to secure this system");
        subtitle.setForeground(WHITE);
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        heading.add(eyebrow);
        heading.add(title);
        heading.add(subtitle);
        root.add(heading, BorderLayout.NORTH);

        JPanel body = new JPanel(new GridBagLayout());
        body.setBackground(BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(24, 34, 28, 34));
        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xE2E8F0)),
                BorderFactory.createEmptyBorder(26, 30, 26, 30)));

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, 8, 0);
        JLabel intro = new JLabel("Choose your Admin sign-in details");
        intro.setForeground(TEXT);
        intro.setFont(new Font("Segoe UI", Font.BOLD, 18));
        c.gridy = 0;
        c.insets = new Insets(0, 0, 18, 0);
        card.add(intro, c);

        addField(card, c, 1, "USERNAME", usernameField);
        addField(card, c, 3, "PASSWORD", passwordField);
        addField(card, c, 5, "CONFIRM PASSWORD", confirmationField);

        statusLabel.setForeground(ERROR);
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        c.gridy = 7;
        c.insets = new Insets(4, 0, 12, 0);
        card.add(statusLabel, c);

        createButton.setFont(new Font("Segoe UI", Font.BOLD, 14));
        createButton.setForeground(WHITE);
        createButton.setBackground(BLUE);
        createButton.setFocusPainted(false);
        createButton.setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));
        UiTheme.styleButton(createButton, BLUE, WHITE);
        c.gridy = 8;
        c.insets = new Insets(0, 0, 0, 0);
        card.add(createButton, c);

        body.add(card);
        root.add(body, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(BACKGROUND);
        footer.setBorder(BorderFactory.createEmptyBorder(13, 20, 14, 20));
        JLabel note = new JLabel("Your password will be stored as a secure hash", SwingConstants.CENTER);
        note.setForeground(MUTED);
        note.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        footer.add(note, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        return root;
    }

    private static void addField(JPanel card, GridBagConstraints c, int labelRow,
            String label, JTextField field) {
        JLabel fieldLabel = new JLabel(label);
        fieldLabel.setForeground(new Color(0x173B67));
        fieldLabel.setFont(new Font("Segoe UI", Font.BOLD, 11));
        c.gridy = labelRow;
        c.insets = new Insets(0, 0, 7, 0);
        card.add(fieldLabel, c);
        field.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        field.setForeground(TEXT);
        field.setBackground(WHITE);
        UiTheme.styleTextComponent(field);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xE2E8F0)),
                BorderFactory.createEmptyBorder(10, 11, 10, 11)));
        field.setPreferredSize(new Dimension(0, 44));
        c.gridy = labelRow + 1;
        c.insets = new Insets(0, 0, 15, 0);
        card.add(field, c);
    }

    private void createAdmin() {
        char[] password = passwordField.getPassword();
        char[] confirmation = confirmationField.getPassword();
        try {
            String username = usernameField.getText().trim();
            if (username.isBlank() || password.length == 0) {
                showError("Enter a username and password.");
                return;
            }
            if (!Arrays.equals(password, confirmation)) {
                showError("The passwords do not match.");
                return;
            }

            setBusy(true);
            adminDAO.createFirstAdmin(username, new String(password));
            new LoginFrame().setVisible(true);
            dispose();
        } catch (SQLException exception) {
            if (exception.getMessage() != null && exception.getMessage().contains("already exists")) {
                new LoginFrame().setVisible(true);
                dispose();
            } else {
                showError("Unable to create the Admin account. Please try again.");
                setBusy(false);
            }
        } finally {
            Arrays.fill(password, '\0');
            Arrays.fill(confirmation, '\0');
            passwordField.setText("");
            confirmationField.setText("");
        }
    }

    private void showError(String message) {
        statusLabel.setForeground(ERROR);
        statusLabel.setText(message);
    }

    private void setBusy(boolean busy) {
        usernameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
        confirmationField.setEnabled(!busy);
        createButton.setEnabled(!busy);
    }
}
