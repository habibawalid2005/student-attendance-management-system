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
- Password hashing for teacher accounts and Admin environment credentials.

## Roles and permissions

**Admin** access is configured through environment variables. Admins can manage student and teacher records, courses, teacher assignments, enrollments, sessions, attendance, and reports. Admins can also use bulk import.

**Teacher** accounts are managed by an Admin. A Teacher can view assigned courses and their sessions, and record attendance for sessions belonging to those courses. Teacher access is scoped to the authenticated teacher account.

## Technology

- Java 21
- Maven
- Java Swing desktop UI
- SQLite with Xerial SQLite JDBC
- Apache POI for Excel `.xlsx` templates and imports
- JUnit-free standalone Java integration checks executed by Maven

## Database overview

The application initializes seven related tables in `database/attendance.db`:

| Table | Purpose |
| --- | --- |
| `students` | Student contact and enrollment details |
| `teachers` | Teacher accounts and password hashes |
| `courses` | Course catalogue |
| `course_teachers` | Teacher-to-course assignments |
| `student_courses` | Student course enrollments |
| `sessions` | Scheduled course sessions and their status |
| `attendance` | A student's attendance status for a session |

Schema creation, indexes, and the legacy schema migration are implemented in `src/database/DatabaseInitializer.java`. Runtime data is kept outside the source tree in the local `database/` directory.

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

## Configure the Admin account

Set both environment variables before launching the application:

- `SAS_ADMIN_USERNAME`: Admin login name.
- `SAS_ADMIN_PASSWORD_HASH`: PBKDF2-HMAC-SHA256 hash of the Admin password.

Generate a hash from an interactive terminal after compiling the project. The command prompts without echoing the password and prints the resulting hash:

```shell
mvn compile
java -cp out database.AdminAuthenticator --hash-password
```

For PowerShell, set the values for the current terminal session (paste the hash produced above):

```powershell
$env:SAS_ADMIN_USERNAME = 'admin'
$env:SAS_ADMIN_PASSWORD_HASH = '<paste-generated-hash-here>'
mvn exec:java
```

Use a unique, strong password and keep the password and hash in a secure local secret store. Never commit either value or place them in a shared `.env` file. The configured Admin account is separate from Teacher accounts stored in the database.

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
- Teacher passwords and the Admin password are verified using PBKDF2-HMAC-SHA256 hashes. Keep Admin configuration in environment variables or a secure local secret store.
- The project `.gitignore` excludes the local database directory, build outputs, screenshots and image files, spreadsheets, secrets, and IDE/OS temporary files.
- Before sharing a database or backup for debugging, remove or anonymize all personal records.
