# Student Attendance Management System (SAMS)

SAMS is a desktop application for managing student records, course assignments, class sessions, and attendance in one local SQLite database. It provides separate Admin and Teacher workflows and includes validated Excel imports for common setup tasks.

## Features

- Dashboard with current student, teacher, course, and session totals.
- Student and teacher directory management.
- Course creation, teacher assignments, and student enrollments.
- Session scheduling and attendance recording.
- Attendance reports by course and date range.
- Excel `.xlsx` templates, row validation, import previews, and atomic imports.
- Local SQLite initialization and migration support.
- Password hashing for Admin and Teacher accounts stored in SQLite.

## Roles and permissions

**Admin** accounts are stored in SQLite. Admins can manage student and teacher records, courses, teacher assignments, enrollments, sessions, attendance, and reports. Admins can also use bulk import.

**Teacher** accounts are managed by an Admin. A Teacher can view assigned courses and their sessions, and record attendance for sessions belonging to those courses. Teacher access is scoped to the authenticated teacher account.

## Technology

- Java 21
- Maven
- Java Swing desktop UI
- SQLite with Xerial SQLite JDBC
- Apache POI for Excel `.xlsx` templates and imports
- JUnit-free standalone Java integration checks executed by Maven

## Database overview

The application initializes eight related tables in `database/attendance.db`:

| Table | Purpose |
| --- | --- |
| `students` | Student contact and enrollment details |
| `teachers` | Teacher accounts and password hashes |
| `admins` | Admin usernames, password hashes, and creation timestamps |
| `courses` | Course catalogue |
| `course_teachers` | Teacher-to-course assignments |
| `student_courses` | Student course enrollments |
| `sessions` | Scheduled course sessions and their status |
| `attendance` | A student's attendance status for a session |

Schema creation, indexes, and migrations are implemented in `src/database/DatabaseInitializer.java`. Before upgrading an existing database, the initializer creates a SQLite snapshot in `database/backups/`. Runtime data is kept outside the source tree in the local `database/` directory.

## Project structure

```text
src/
  Main.java                 Application entry point
  database/                 SQLite access, authentication, schema, imports, reports
  models/                   Student, Teacher, Course, Session, Attendance models
  ui/                       Swing screens and role-scoped workflows
test/
  database/                 Persistence, migration, authentication, and import checks
  ui/                       UI provider and access-control integration checks
pom.xml                     Maven dependencies, build, and test configuration
```

Generated build output, the local `database/` directory, and presentation assets are intentionally excluded from version control.

## Prerequisites

- Java Development Kit (JDK) 21
- Apache Maven 3.9 or later

Confirm the tools are available:

```shell
java -version
mvn -version
```

## Build and run

From the project root:

```shell
mvn clean package
mvn exec:java
```

On first launch, SAMS creates the local `database/attendance.db` file and initializes the schema. Keep the working directory writable so the application can create and update this database.

## Create the first Admin account

Launch the application with `mvn exec:java`. When the database contains no Admin account, the application opens a dedicated **Create Admin Account** screen before sign-in. Enter a username, password, and confirmation; the password fields hide typed characters. After the account is saved, the application opens the normal sign-in screen. Later launches go directly to sign-in. Setup never selects a default username or password.

Admin passwords are hashed with the existing PBKDF2-HMAC-SHA256 `PasswordHasher` before they are stored in the SQLite `admins` table. Plain-text passwords are not written to the database. Admin sign-in then works from the same local account store after restarting the application.

## Tests

Run the project's standalone integration suite with:

```shell
mvn exec:java -Dexec.mainClass=database.DatabaseInitializer
mvn clean test
```

The first command initializes the local schema required by the integration checks on a fresh checkout. The Maven Surefire phase is skipped because the checks are standalone `main` programs; the `exec-maven-plugin` runs `IntegrationTestSuite` during Maven's `test` phase. The test fixtures add and remove their own records in the local database, so use a disposable development database when testing.

## Bulk Excel import

From the Admin workspace, select **Bulk Import**, choose an import type, and download its `.xlsx` template. Supported types are Students, Teachers, Courses, Student Enrollments, and Teacher Assignments. Fill in the required columns, select the workbook, and choose **Validate data**. Review all row-level errors and warnings before confirming the import. The application rechecks references and writes the validated batch in a SQLite transaction; if a row fails, the batch is rolled back. Teacher passwords are hashed before storage and omitted from the preview.

Treat completed import workbooks as confidential data files. They may contain personal information or account passwords, and are excluded from Git by default.

## Screenshots

Screenshots are intentionally omitted from the repository.

## Security and data handling

- The SQLite database contains personal and attendance records and is stored locally without application-level encryption. Protect the computer, database file, and backups with appropriate filesystem and device security.
- Never commit the database, its backups, SQLite `-wal`/`-shm`/journal files, imported spreadsheets, credentials, password hashes, or screenshots containing user information.
- Teacher and Admin passwords are verified using PBKDF2-HMAC-SHA256 hashes. The `admins` table stores only the Admin username, password hash, and account creation time.
- The project `.gitignore` excludes the local database directory, build outputs, screenshots and image files, spreadsheets, secrets, and IDE/OS temporary files.
- Before sharing a database or backup for debugging, remove or anonymize all personal records.
