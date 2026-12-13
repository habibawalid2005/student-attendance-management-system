package database;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Shared setup for integration tests that need persisted Admin identities. */
public final class TestAdminSupport {
    private static final List<String> CREATED_USERNAMES = new ArrayList<>();
    private TestAdminSupport() { }

    public static AdminAuthenticator authenticator(String username, String password, TeacherDAO teacherDAO)
            throws SQLException {
        new AdminDAO().addAdmin(username, password);
        synchronized (CREATED_USERNAMES) { CREATED_USERNAMES.add(username); }
        return new AdminAuthenticator(teacherDAO);
    }

    public static void delete(String username) throws SQLException {
        new AdminDAO().deleteAdmin(username);
    }

    public static void cleanup() throws SQLException {
        synchronized (CREATED_USERNAMES) {
            for (String username : CREATED_USERNAMES) new AdminDAO().deleteAdmin(username);
            CREATED_USERNAMES.clear();
        }
    }
}
