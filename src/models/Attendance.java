package models;

/** Java model for the attendance table. */
public class Attendance {
    private long attendanceId;
    private long studentId;
    private long sessionId;
    private String status;
    private String recordedAt;

    public Attendance() {
    }

    public Attendance(long attendanceId, long studentId, long sessionId, String status, String recordedAt) {
        this.attendanceId = attendanceId;
        this.studentId = studentId;
        this.sessionId = sessionId;
        this.status = status;
        this.recordedAt = recordedAt;
    }

    public long getAttendanceId() {
        return attendanceId;
    }

    public void setAttendanceId(long attendanceId) {
        this.attendanceId = attendanceId;
    }

    public long getStudentId() {
        return studentId;
    }

    public void setStudentId(long studentId) {
        this.studentId = studentId;
    }

    public long getSessionId() {
        return sessionId;
    }

    public void setSessionId(long sessionId) {
        this.sessionId = sessionId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(String recordedAt) {
        this.recordedAt = recordedAt;
    }

    @Override
    public String toString() {
        return "Attendance{attendanceId=" + attendanceId + ", studentId=" + studentId + ", sessionId=" + sessionId
                + ", status='" + status + "', recordedAt='" + recordedAt + "'}";
    }
}
