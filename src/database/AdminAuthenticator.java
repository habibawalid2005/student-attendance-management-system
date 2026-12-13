package database;

import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.io.Console;
import java.util.Collections;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import models.Teacher;

/** Authenticates environment-configured Admin credentials or stored teacher accounts. */
public final class AdminAuthenticator {
    public static final String ADMIN_USERNAME_ENV = "SAS_ADMIN_USERNAME";
    public static final String ADMIN_PASSWORD_HASH_ENV = "SAS_ADMIN_PASSWORD_HASH";

    private final String adminUsername;
    private final String adminPasswordHash;
    private final TeacherDAO teacherDAO;
    private final Set<AuthenticatedUser> activeSessions =
            Collections.newSetFromMap(new IdentityHashMap<>());

    /** Reads the optional Admin username and password hash from the process environment. */
    public AdminAuthenticator() {
        this(System.getenv(), new TeacherDAO());
    }

    /** Reads the optional Admin username and password hash from the process environment. */
    public AdminAuthenticator(TeacherDAO teacherDAO) {
        this(System.getenv(), teacherDAO);
    }

    /** Constructor for controlled local configuration and authentication tests. */
    public AdminAuthenticator(Map<String, String> environment, TeacherDAO teacherDAO) {
        Objects.requireNonNull(environment, "environment must not be null");
        this.teacherDAO = Objects.requireNonNull(teacherDAO, "teacherDAO must not be null");
        this.adminUsername = trimToNull(environment.get(ADMIN_USERNAME_ENV));
        this.adminPasswordHash = trimToNull(environment.get(ADMIN_PASSWORD_HASH_ENV));
    }

    /** Returns whether both Admin environment values are configured. */
    public boolean isAdminConfigured() {
        return adminUsername != null && adminPasswordHash != null;
    }

    /**
     * Authenticates an Admin by environment-configured username/hash, otherwise
     * delegates to TeacherDAO. Returns {@code null} for invalid credentials.
     */
    public AuthenticatedUser authenticate(String username, String password) throws SQLException {
        String normalizedUsername = trimToNull(username);
        if (normalizedUsername == null || password == null || password.isBlank()) {
            return null;
        }

        if (isAdminConfigured() && adminUsername.equals(normalizedUsername)) {
            try {
                return PasswordHashVerifier.verify(password, adminPasswordHash)
                        ? issueSession(Role.ADMIN, adminUsername, null)
                        : null;
            } catch (GeneralSecurityException exception) {
                throw new SQLException("Could not verify Admin credentials.", exception);
            }
        }

        Teacher teacher = teacherDAO.authenticateTeacher(normalizedUsername, password);
        return teacher == null
                ? null
                : issueSession(Role.TEACHER, teacher.getUsername(), teacher.getTeacherId());
    }

    /** Returns true only for an authentication result issued by this authenticator. */
    public synchronized boolean isAuthenticated(AuthenticatedUser user) {
        return user != null && activeSessions.contains(user);
    }

    /** Invalidates an issued authentication result, for example during logout. */
    public synchronized void clearSession(AuthenticatedUser user) {
        if (user != null) {
            activeSessions.remove(user);
        }
    }

    private synchronized AuthenticatedUser issueSession(Role role, String username, Long teacherId) {
        AuthenticatedUser user = new AuthenticatedUser(role, username, teacherId);
        activeSessions.add(user);
        return user;
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /** Prompts without echo and prints only a hash for secure local Admin setup. */
    public static void main(String[] args) throws GeneralSecurityException {
        if (args.length != 1 || !"--hash-password".equals(args[0])) {
            System.out.println("Usage: java database.AdminAuthenticator --hash-password");
            return;
        }
        Console console = System.console();
        if (console == null) {
            throw new IllegalStateException("Run this command from an interactive terminal to hide password input.");
        }

        char[] password = console.readPassword("Choose the initial Admin password: ");
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("A nonblank Admin password is required.");
        }
        try {
            System.out.println(PasswordHasher.hash(new String(password)));
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    public enum Role {
        ADMIN,
        TEACHER
    }

    /** Authentication identity without password or password-hash data. */
    public record AuthenticatedUser(Role role, String username, Long teacherId) {
    }
}
