package database;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Set;
import models.Teacher;

/** Authenticates database-backed Admin and Teacher accounts. */
public final class AdminAuthenticator {
    private final AdminDAO adminDAO;
    private final TeacherDAO teacherDAO;
    private final Set<AuthenticatedUser> activeSessions =
            Collections.newSetFromMap(new IdentityHashMap<>());

    public AdminAuthenticator() {
        this(new AdminDAO(), new TeacherDAO());
    }

    public AdminAuthenticator(TeacherDAO teacherDAO) {
        this(new AdminDAO(), teacherDAO);
    }

    public AdminAuthenticator(AdminDAO adminDAO, TeacherDAO teacherDAO) {
        this.adminDAO = Objects.requireNonNull(adminDAO, "adminDAO must not be null");
        this.teacherDAO = Objects.requireNonNull(teacherDAO, "teacherDAO must not be null");
    }

    /** Authenticates a persisted Admin first, then checks the Teacher account store. */
    public AuthenticatedUser authenticate(String username, String password) throws SQLException {
        if (username == null || username.isBlank() || password == null || password.isBlank()) return null;
        String normalizedUsername = username.trim();
        String adminUsername = adminDAO.authenticate(normalizedUsername, password);
        if (adminUsername != null) return issueSession(Role.ADMIN, adminUsername, null);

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
        if (user != null) activeSessions.remove(user);
    }

    private synchronized AuthenticatedUser issueSession(Role role, String username, Long teacherId) {
        AuthenticatedUser user = new AuthenticatedUser(role, username, teacherId);
        activeSessions.add(user);
        return user;
    }

    public enum Role { ADMIN, TEACHER }

    /** Authentication identity without password or password-hash data. */
    public record AuthenticatedUser(Role role, String username, Long teacherId) { }
}
