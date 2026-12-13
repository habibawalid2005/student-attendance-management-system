package models;

/** Java model for the sessions table. */
public class Session {
    private long sessionId;
    private long courseId;
    private long teacherId;
    private String sessionDate;
    private String startTime;
    private String endTime;
    private String status;

    public Session() {
    }

    public Session(long sessionId, long courseId, long teacherId, String sessionDate, String startTime,
            String endTime, String status) {
        this.sessionId = sessionId;
        this.courseId = courseId;
        this.teacherId = teacherId;
        this.sessionDate = sessionDate;
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = status;
    }

    public long getSessionId() {
        return sessionId;
    }

    public void setSessionId(long sessionId) {
        this.sessionId = sessionId;
    }

    public long getCourseId() {
        return courseId;
    }

    public void setCourseId(long courseId) {
        this.courseId = courseId;
    }

    public long getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(long teacherId) {
        this.teacherId = teacherId;
    }

    public String getSessionDate() {
        return sessionDate;
    }

    public void setSessionDate(String sessionDate) {
        this.sessionDate = sessionDate;
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public void setEndTime(String endTime) {
        this.endTime = endTime;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    @Override
    public String toString() {
        return "Session{sessionId=" + sessionId + ", courseId=" + courseId + ", teacherId=" + teacherId
                + ", sessionDate='" + sessionDate + "', startTime='" + startTime + "', endTime='" + endTime
                + "', status='" + status + "'}";
    }
}
