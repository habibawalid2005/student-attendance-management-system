package database;

import java.util.UUID;
import models.Student;

public final class StudentDAOTest {
    private StudentDAOTest() { }
    public static void main(String[] args) throws Exception {
        StudentDAO dao=new StudentDAO();String token=UUID.randomUUID().toString().replace("-","");
        Student student=new Student(0,"DAO Test "+token,"dao."+token+"@example.test","+20 100 000 0000","Testing",2026);
        try{
            dao.addStudent(student);require(student.getStudentId()>0,"insert assigns id");
            Student found=dao.getStudentById(student.getStudentId());require(found!=null&&found.getEmail().equals(student.getEmail()),"student fields persist");
            found.setName("Updated "+token);dao.updateStudent(found);require(dao.getStudentById(found.getStudentId()).getName().equals(found.getName()),"student edit persists");
            require(dao.searchStudents(token).stream().anyMatch(s->s.getStudentId()==student.getStudentId()),"search works");
            dao.deleteStudent(student.getStudentId());require(dao.getStudentById(student.getStudentId())==null,"student delete works");
            System.out.println("StudentDAO integration checks passed.");
        }finally{if(student.getStudentId()>0&&dao.getStudentById(student.getStudentId())!=null)dao.deleteStudent(student.getStudentId());}
    }
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
