import java.util.List;

/** Runs all standalone integration-test mains in a deterministic sequence. */
public final class IntegrationTestSuite {
    private IntegrationTestSuite() { }

    public static void main(String[] args) throws Exception {
        List<TestCase> tests = List.of(
                new TestCase("MainStartupTest", MainStartupTest::main),
                new TestCase("database.DatabaseMigrationTest", database.DatabaseMigrationTest::main),
                new TestCase("database.BulkImportServiceTest", database.BulkImportServiceTest::main),
                new TestCase("database.StudentDAOTest", database.StudentDAOTest::main),
                new TestCase("database.TeacherDAOTest", database.TeacherDAOTest::main),
                new TestCase("database.CourseDAOTest", database.CourseDAOTest::main),
                new TestCase("database.StudentCourseDAOTest", database.StudentCourseDAOTest::main),
                new TestCase("database.SessionDAOTest", database.SessionDAOTest::main),
                new TestCase("database.AttendanceDAOTest", database.AttendanceDAOTest::main),
                new TestCase("database.AttendanceBatchTransactionTest", database.AttendanceBatchTransactionTest::main),
                new TestCase("database.AdminAuthenticatorTest", database.AdminAuthenticatorTest::main),
                new TestCase("ui.DashboardFrameTest", ui.DashboardFrameTest::main),
                new TestCase("ui.StudentsFrameTest", ui.StudentsFrameTest::main),
                new TestCase("ui.EnrollmentsFrameTest", ui.EnrollmentsFrameTest::main),
                new TestCase("ui.MyCoursesFrameTest", ui.MyCoursesFrameTest::main),
                new TestCase("ui.TeachersFrameTest", ui.TeachersFrameTest::main),
                new TestCase("ui.CoursesFrameTest", ui.CoursesFrameTest::main),
                new TestCase("ui.SessionsFrameTest", ui.SessionsFrameTest::main),
                new TestCase("ui.AttendanceFrameTest", ui.AttendanceFrameTest::main),
                new TestCase("ui.ReportsFrameTest", ui.ReportsFrameTest::main));

        try {
            for (TestCase test : tests) {
                System.out.println("[ RUN      ] " + test.name());
                try {
                    test.main().run(args);
                    System.out.println("[       OK ] " + test.name());
                } catch (Throwable failure) {
                    System.err.println("[  FAILED  ] " + test.name());
                    throw new AssertionError("Standalone integration test failed: " + test.name(), failure);
                }
            }
            System.out.println("All " + tests.size() + " standalone integration tests passed.");
        } finally {
            database.TestAdminSupport.cleanup();
        }
    }

    private record TestCase(String name, TestMain main) { }

    @FunctionalInterface
    private interface TestMain { void run(String[] args) throws Exception; }
}
