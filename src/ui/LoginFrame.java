package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Arrays;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;

/** Standalone login screen for Admin and Teacher accounts. */
@SuppressWarnings("serial")
public final class LoginFrame extends JFrame {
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
    private static final Color ERROR = new Color(0xB42318);

    private final AdminAuthenticator authenticator;
    private final JTextField usernameField = new JTextField();
    private final JPasswordField passwordField = new JPasswordField();
    private final JButton loginButton = new JButton("Sign in");
    private final JLabel statusLabel = new JLabel(" ", SwingConstants.CENTER);
    private AuthenticatedUser authenticatedUser;

    public LoginFrame() {
        this(new AdminAuthenticator());
    }

    public LoginFrame(AdminAuthenticator authenticator) {
        super("Student Attendance System | Sign in");
        this.authenticator = authenticator;

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(440, 580));
        setSize(500, 640);
        setLocationRelativeTo(null);
        setContentPane(buildContent());
        wireEvents();
    }

    /** Returns the authenticated role and identity after a successful sign-in. */
    public AuthenticatedUser getAuthenticatedUser() {
        return authenticatedUser;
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
        JLabel title = new JLabel("Welcome back");
        title.setForeground(WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 30));
        title.setBorder(BorderFactory.createEmptyBorder(8, 0, 4, 0));
        JLabel subtitle = new JLabel("Sign in to manage attendance records");
        subtitle.setForeground(WHITE);
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        heading.add(eyebrow);
        heading.add(title);
        heading.add(subtitle);
        root.add(heading, BorderLayout.NORTH);

        JPanel body = new JPanel(new GridBagLayout());
        body.setBackground(BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(28, 34, 32, 34));
        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(28, 30, 26, 30)));
        card.setPreferredSize(new Dimension(390, 330));

        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.insets = new Insets(0, 0, 8, 0);

        JLabel formTitle = new JLabel("Account sign in");
        formTitle.setForeground(TEXT);
        formTitle.setFont(new Font("Segoe UI", Font.BOLD, 20));
        constraints.gridy = 0;
        constraints.insets = new Insets(0, 0, 20, 0);
        card.add(formTitle, constraints);

        JLabel usernameLabel = fieldLabel("USERNAME");
        constraints.gridy = 1;
        constraints.insets = new Insets(0, 0, 7, 0);
        card.add(usernameLabel, constraints);
        styleTextField(usernameField);
        usernameField.setToolTipText("Enter your username");
        constraints.gridy = 2;
        constraints.insets = new Insets(0, 0, 17, 0);
        card.add(usernameField, constraints);

        JLabel passwordLabel = fieldLabel("PASSWORD");
        constraints.gridy = 3;
        constraints.insets = new Insets(0, 0, 7, 0);
        card.add(passwordLabel, constraints);
        styleTextField(passwordField);
        passwordField.setToolTipText("Enter your password");
        constraints.gridy = 4;
        constraints.insets = new Insets(0, 0, 13, 0);
        card.add(passwordField, constraints);

        statusLabel.setForeground(ERROR);
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        constraints.gridy = 5;
        constraints.insets = new Insets(0, 0, 9, 0);
        card.add(statusLabel, constraints);

        loginButton.setFont(new Font("Segoe UI", Font.BOLD, 14));
        loginButton.setForeground(WHITE);
        loginButton.setBackground(BLUE);
        loginButton.setFocusPainted(false);
        loginButton.setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));
        loginButton.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        UiTheme.styleButton(loginButton, BLUE, WHITE);
        constraints.gridy = 6;
        constraints.insets = new Insets(0, 0, 0, 0);
        card.add(loginButton, constraints);

        body.add(card);
        root.add(body, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(BACKGROUND);
        footer.setBorder(BorderFactory.createEmptyBorder(0, 20, 18, 20));
        JLabel footerText = new JLabel("Authorized university staff access", SwingConstants.CENTER);
        footerText.setForeground(MUTED);
        footerText.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        footer.add(footerText, BorderLayout.CENTER);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER),
                BorderFactory.createEmptyBorder(13, 20, 14, 20)));
        root.add(footer, BorderLayout.SOUTH);
        return root;
    }

    private static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(DARK_BLUE);
        label.setFont(new Font("Segoe UI", Font.BOLD, 11));
        return label;
    }

    private static void styleTextField(JTextField field) {
        field.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        field.setForeground(TEXT);
        field.setBackground(WHITE);
        field.setCaretColor(BLUE);
        UiTheme.styleTextComponent(field);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(10, 11, 10, 11)));
        field.setPreferredSize(new Dimension(0, 44));
    }

    private void wireEvents() {
        loginButton.addActionListener(event -> authenticate());
        usernameField.addActionListener(event -> passwordField.requestFocusInWindow());
        passwordField.addActionListener(event -> authenticate());
    }

    private void authenticate() {
        char[] passwordChars = passwordField.getPassword();
        String password = new String(passwordChars);
        Arrays.fill(passwordChars, '\0');
        String username = usernameField.getText().trim();
        passwordField.setText("");

        if (username.isBlank() || password.isBlank()) {
            showError("Enter both your username and password.");
            return;
        }

        setBusy(true);
        statusLabel.setForeground(MUTED);
        statusLabel.setText("Verifying credentials...");

        new SwingWorker<AuthenticatedUser, Void>() {
            @Override
            protected AuthenticatedUser doInBackground() throws Exception {
                return authenticator.authenticate(username, password);
            }

            @Override
            protected void done() {
                try {
                    authenticatedUser = get();
                    if (authenticatedUser == null) {
                        showError("Invalid username or password.");
                    } else {
                        DashboardFrame dashboard = new DashboardFrame(authenticator, authenticatedUser);
                        dashboard.setVisible(true);
                        dispose();
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Sign in was interrupted. Please try again.");
                } catch (ExecutionException exception) {
                    showError("Unable to access the account store. Please try again.");
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private void showError(String message) {
        authenticatedUser = null;
        statusLabel.setForeground(ERROR);
        statusLabel.setText(message);
    }

    private void setBusy(boolean busy) {
        usernameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
        loginButton.setEnabled(!busy);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Keep Swing's default look and feel when the platform theme is unavailable.
            }
            new LoginFrame().setVisible(true);
        });
    }
}
