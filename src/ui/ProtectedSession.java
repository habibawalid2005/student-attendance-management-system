package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import java.util.Objects;
import javax.swing.JFrame;
import javax.swing.JOptionPane;

/** Shared active-session checks for protected screen operations. */
final class ProtectedSession {
    static final String EXPIRED_MESSAGE = "Your sign-in session has expired. Sign in again to continue.";

    private ProtectedSession() { }

    /**
     * Holds the authenticator monitor for the complete operation. Logout takes
     * the same monitor, so it cannot finish while a protected DB operation is
     * still running.
     */
    static <T, E extends Exception> T execute(
            AdminAuthenticator authenticator, AuthenticatedUser user, Operation<T, E> operation) throws E {
        Objects.requireNonNull(operation, "operation must not be null");
        if (authenticator == null) throw new ExpiredSessionException();
        synchronized (authenticator) {
            requireActive(authenticator, user);
            return operation.run();
        }
    }

    static void requireActive(AdminAuthenticator authenticator, AuthenticatedUser user) {
        if (authenticator == null || user == null || !authenticator.isAuthenticated(user)) {
            throw new ExpiredSessionException();
        }
    }

    /** Shows an expired-session message and closes the protected screen. */
    static boolean closeIfExpired(JFrame frame, String message, String title) {
        if (message == null || !message.startsWith(EXPIRED_MESSAGE)) return false;
        JOptionPane.showMessageDialog(frame, EXPIRED_MESSAGE, title, JOptionPane.WARNING_MESSAGE);
        frame.dispose();
        return true;
    }

    interface Operation<T, E extends Exception> { T run() throws E; }

    static final class ExpiredSessionException extends SecurityException {
        private static final long serialVersionUID = 1L;
        ExpiredSessionException() { super(EXPIRED_MESSAGE); }
    }
}
