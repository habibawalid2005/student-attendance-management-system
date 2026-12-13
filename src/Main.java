import database.DatabaseInitializer;
import database.AdminDAO;
import java.awt.GraphicsEnvironment;
import java.sql.SQLException;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import ui.LoginFrame;
import ui.AdminSetupFrame;
import ui.UiTheme;

/** Official application entry point for StudentAttendanceSystem. */
public final class Main {
    private Main() { }

    public static void main(String[] args) {
        initializeAndLaunch(DatabaseInitializer::initializeDatabase,
                SwingUtilities::invokeLater, Main::openLogin, Main::showStartupError);
    }

    /** Initializes storage before asking the UI scheduler to open the login screen. */
    static boolean initializeAndLaunch(DatabaseStartup startup, UiScheduler scheduler,
            Runnable launchLogin, StartupErrorHandler errorHandler) {
        try {
            startup.initialize();
        } catch (Exception exception) {
            errorHandler.show(exception);
            return false;
        }
        scheduler.schedule(launchLogin);
        return true;
    }

    private static void openLogin() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Login UI must be launched on the Swing Event Dispatch Thread.");
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Keep Swing's default look and feel if the platform theme is unavailable.
        }
        UiTheme.installDefaults();
        try {
            if (new AdminDAO().hasAdmins()) {
                new LoginFrame().setVisible(true);
            } else {
                new AdminSetupFrame().setVisible(true);
            }
        } catch (SQLException exception) {
            showStartupError(exception);
        }
    }

    private static void showStartupError(Exception exception) {
        String detail = exception.getMessage();
        String message = "StudentAttendanceSystem could not initialize the local attendance database.\n"
                + (detail == null || detail.isBlank() ? "Check the database file and folder permissions." : detail);
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println(message);
            return;
        }
        JOptionPane.showMessageDialog(null, message, "StudentAttendanceSystem startup failed",
                JOptionPane.ERROR_MESSAGE);
    }

    @FunctionalInterface
    interface DatabaseStartup { void initialize() throws Exception; }

    @FunctionalInterface
    interface UiScheduler { void schedule(Runnable task); }

    @FunctionalInterface
    interface StartupErrorHandler { void show(Exception exception); }
}
