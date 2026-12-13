import database.DBConnection;
import database.DatabaseInitializer;
import database.StudentDAO;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import models.Student;

/** Startup checks for the official application entry point. */
public final class MainStartupTest {
    private MainStartupTest() { }

    public static void main(String[] args) throws Exception {
        StudentDAO studentDAO = new StudentDAO();
        String token = UUID.randomUUID().toString().replace("-", "");
        Student existing = new Student(0, "Startup Preservation " + token, "startup." + token + "@example.test", "+20 100 000 0000", "Software", 2026);
        AtomicBoolean initialized = new AtomicBoolean(false);
        AtomicReference<Exception> startupError = new AtomicReference<>();
        AtomicBoolean launchOnEdt = new AtomicBoolean(false);
        CountDownLatch launchFinished = new CountDownLatch(1);

        try {
            studentDAO.addStudent(existing);
            String originalEmail = existing.getEmail();

            boolean launched = Main.initializeAndLaunch(() -> {
                DatabaseInitializer.initializeDatabase();
                Student afterInitialization = studentDAO.getStudentById(existing.getStudentId());
                require(afterInitialization != null, "database initialization must preserve existing student data");
                require(originalEmail.equals(afterInitialization.getEmail()),
                        "database initialization must preserve student profile data");
                initialized.set(true);
            }, task -> {
                require(initialized.get(), "UI scheduling must happen after database initialization finishes");
                SwingUtilities.invokeLater(() -> {
                    launchOnEdt.set(SwingUtilities.isEventDispatchThread());
                    task.run();
                    launchFinished.countDown();
                });
            }, () -> require(SwingUtilities.isEventDispatchThread(),
                    "the login launch callback must run on the Event Dispatch Thread"), startupError::set);

            require(launched && initialized.get(), "successful initialization should schedule the login launch");
            require(launchFinished.await(Duration.ofSeconds(10).toMillis(), TimeUnit.MILLISECONDS),
                    "scheduled login launch should complete");
            require(launchOnEdt.get(), "login launch must run on the Swing Event Dispatch Thread");
            require(startupError.get() == null, "successful startup must not report an error");

            try (Connection connection = DBConnection.getConnection();
                    PreparedStatement statement = connection.prepareStatement("PRAGMA foreign_keys");
                    var resultSet = statement.executeQuery()) {
                require(resultSet.next() && resultSet.getInt(1) == 1,
                        "the application database connection should keep foreign keys enabled");
            }

            AtomicBoolean failureScheduledUi = new AtomicBoolean(false);
            AtomicReference<Exception> handledError = new AtomicReference<>();
            Exception initializationFailure = new IllegalStateException("injected startup failure");
            boolean failedStartupLaunched = Main.initializeAndLaunch(
                    () -> { throw initializationFailure; },
                    task -> failureScheduledUi.set(true),
                    () -> failureScheduledUi.set(true),
                    handledError::set);
            require(!failedStartupLaunched, "failed database initialization must stop startup");
            require(!failureScheduledUi.get(), "failed initialization must not schedule or launch the UI");
            require(handledError.get() == initializationFailure,
                    "startup failure should be passed to the error handler without being lost");

            System.out.println("MainStartup integration checks passed.");
        } finally {
            if (existing.getStudentId() > 0) studentDAO.deleteStudent(existing.getStudentId());
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
