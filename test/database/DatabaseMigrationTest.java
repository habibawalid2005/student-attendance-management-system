package database;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

/** Verifies the legacy-to-manual schema migration against an isolated SQLite file. */
public final class DatabaseMigrationTest {
    private DatabaseMigrationTest() { }
    public static void main(String[] args) throws Exception {
        Path file=Files.createTempFile("sams-legacy-", ".db");
        try(Connection c=DriverManager.getConnection("jdbc:sqlite:"+file.toAbsolutePath());Statement s=c.createStatement()){
            s.execute("PRAGMA foreign_keys=ON");
            s.execute("CREATE TABLE admins(admin_id INTEGER PRIMARY KEY AUTOINCREMENT,username TEXT NOT NULL UNIQUE,password_hash TEXT NOT NULL,created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
            s.execute("INSERT INTO admins(username,password_hash) VALUES('existing_admin','admin-hash-sentinel')");
            s.execute("CREATE TABLE students(student_id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,email TEXT UNIQUE NOT NULL,phone TEXT NOT NULL,department TEXT NOT NULL,enrollment_year INTEGER NOT NULL,username TEXT UNIQUE NOT NULL,password TEXT NOT NULL)");
            s.execute("CREATE TABLE teachers(teacher_id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,email TEXT UNIQUE NOT NULL,phone TEXT NOT NULL,department TEXT NOT NULL,username TEXT UNIQUE NOT NULL,password TEXT NOT NULL)");
            s.execute("CREATE TABLE courses(course_id INTEGER PRIMARY KEY AUTOINCREMENT,course_code TEXT UNIQUE NOT NULL,course_name TEXT NOT NULL,description TEXT,credit_hours INTEGER)");
            s.execute("CREATE TABLE course_teachers(assignment_id INTEGER PRIMARY KEY AUTOINCREMENT,course_id INTEGER NOT NULL REFERENCES courses(course_id),teacher_id INTEGER NOT NULL REFERENCES teachers(teacher_id),UNIQUE(course_id,teacher_id))");
            s.execute("CREATE TABLE student_courses(student_course_id INTEGER PRIMARY KEY AUTOINCREMENT,student_id INTEGER NOT NULL REFERENCES students(student_id),course_id INTEGER NOT NULL REFERENCES courses(course_id),enrolled_at TEXT DEFAULT CURRENT_TIMESTAMP,UNIQUE(student_id,course_id))");
            s.execute("CREATE TABLE sessions(session_id INTEGER PRIMARY KEY AUTOINCREMENT,course_id INTEGER NOT NULL REFERENCES courses(course_id),teacher_id INTEGER NOT NULL REFERENCES teachers(teacher_id),session_date TEXT NOT NULL,start_time TEXT NOT NULL,end_time TEXT NOT NULL,qr_token TEXT UNIQUE NOT NULL,qr_code_image TEXT,status TEXT NOT NULL)");
            s.execute("CREATE TABLE attendance(attendance_id INTEGER PRIMARY KEY AUTOINCREMENT,student_id INTEGER NOT NULL REFERENCES students(student_id),session_id INTEGER NOT NULL REFERENCES sessions(session_id),status TEXT NOT NULL,recorded_at TEXT DEFAULT CURRENT_TIMESTAMP,ip_address TEXT,UNIQUE(student_id,session_id))");
            s.execute("INSERT INTO students VALUES(1,'Student','student@example.test','1','CS',2024,'legacy_student','student_hash')");
            s.execute("INSERT INTO teachers VALUES(1,'Teacher','teacher@example.test','2','CS','legacy_teacher','$pbkdf2-sha256$existing-hash')");
            s.execute("INSERT INTO courses VALUES(1,'C1','Course','description',3)");s.execute("INSERT INTO course_teachers VALUES(1,1,1)");
            s.execute("INSERT INTO student_courses VALUES(1,1,1,'2026-01-01')");s.execute("INSERT INTO sessions VALUES(1,1,1,'2026-01-02','09:00','10:00','legacy-token','database/qr_codes/session_1.png','OPEN')");
            s.execute("INSERT INTO attendance VALUES(1,1,1,'PRESENT','2026-01-02 10:00:00','127.0.0.1')");
            DatabaseInitializer.migrateLegacySchema(c);
            require(count(c,"students")==1&&count(c,"teachers")==1&&count(c,"courses")==1&&count(c,"course_teachers")==1&&count(c,"student_courses")==1&&count(c,"sessions")==1&&count(c,"attendance")==1,"migration preserves every application row");
            require(value(c,"SELECT password_hash FROM teachers").equals("$pbkdf2-sha256$existing-hash"),"teacher hash is preserved");
            require(count(c,"admins")==1&&value(c,"SELECT username FROM admins").equals("existing_admin")&&value(c,"SELECT password_hash FROM admins").equals("admin-hash-sentinel"),"migration preserves an existing Admin table and account");
            require(columns(c,"students").equals("student_id,name,email,phone,department,enrollment_year"),"student login columns are removed");
            require(columns(c,"sessions").equals("session_id,course_id,teacher_id,session_date,start_time,end_time,status"),"QR session fields are removed");
            require(columns(c,"attendance").equals("attendance_id,student_id,session_id,status,recorded_at"),"IP metadata is removed");
            try(ResultSet fk=s.executeQuery("PRAGMA foreign_key_check")){require(!fk.next(),"migrated foreign keys are valid");}
            require(value(c,"PRAGMA integrity_check").equals("ok"),"migrated database integrity is valid");
            s.execute("INSERT INTO students(student_id,name,email,phone,department,enrollment_year) VALUES(2,'Student 2','student2@example.test','2','CS',2025)");
            expectFailure(s,"INSERT INTO attendance(student_id,session_id,status) VALUES(2,1,'LATE')");
            expectFailure(s,"INSERT INTO attendance(student_id,session_id,status) VALUES(1,1,'PRESENT')");
            expectFailure(s,"INSERT INTO sessions(course_id,teacher_id,session_date,start_time,end_time,status) VALUES(1,1,'2026-01-03','09:00','10:00','PAUSED')");
            System.out.println("Database migration integration checks passed.");
        }finally{Files.deleteIfExists(file);}
    }
    private static long count(Connection c,String table)throws Exception{return Long.parseLong(value(c,"SELECT count(*) FROM "+table));}
    private static String value(Connection c,String sql)throws Exception{try(Statement s=c.createStatement();ResultSet r=s.executeQuery(sql)){r.next();return r.getString(1);}}
    private static String columns(Connection c,String table)throws Exception{try(Statement s=c.createStatement();ResultSet r=s.executeQuery("PRAGMA table_info("+table+")")){StringBuilder b=new StringBuilder();while(r.next()){if(!b.isEmpty())b.append(',');b.append(r.getString("name"));}return b.toString();}}
    private static void expectFailure(Statement s,String sql)throws Exception{try{s.execute(sql);throw new AssertionError("constraint should reject: "+sql);}catch(java.sql.SQLException expected){}}
    private static void require(boolean ok,String m){if(!ok)throw new AssertionError(m);}
}
