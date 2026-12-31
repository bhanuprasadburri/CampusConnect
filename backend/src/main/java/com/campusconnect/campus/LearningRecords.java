package com.campusconnect.campus;
import com.campusconnect.campus.CampusRecords.ScopedRecord;
import jakarta.persistence.*;
import java.time.Instant;

public final class LearningRecords {
    private LearningRecords(){}
    @Entity(name="LearningCourse") @Table(name="cc_learning_courses")
    public static class Course extends ScopedRecord {
        public String instructorId,title,department;
        @Column(length=4000) public String description;
        public boolean published;
    }
    @Entity(name="LearningLesson") @Table(name="cc_learning_lessons")
    public static class Lesson extends ScopedRecord {
        public String courseId,title;
        @Column(length=12000) public String content;
        @Column(length=600) public String resourceUrl;
        public int position;
    }
    @Entity(name="LearningEnrollment") @Table(name="cc_learning_enrollments",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","studentId","courseId"}))
    public static class Enrollment extends ScopedRecord {
        public String courseId,studentId;
    }
    @Entity(name="LearningCompletion") @Table(name="cc_learning_completion",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","studentId","lessonId"}))
    public static class Completion extends ScopedRecord {
        public String studentId,lessonId,courseId;
    }
    @Entity(name="LearningAssessment") @Table(name="cc_learning_assessments")
    public static class Assessment extends ScopedRecord {
        public String courseId,title;
        public int durationMinutes,passPercentage,maxFlags=5;
        public boolean published;
    }
    @Entity(name="LearningQuestion") @Table(name="cc_learning_questions")
    public static class Question extends ScopedRecord {
        public String assessmentId,type;
        @Column(length=4000) public String prompt;
        @Column(length=1000) public String optionA,optionB,optionC,optionD;
        @Column(length=1000) public String correctAnswer;
        public int marks;
    }
    @Entity(name="LearningAttempt") @Table(name="cc_learning_attempts",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","studentId","assessmentId"}))
    public static class Attempt extends ScopedRecord {
        public String studentId,assessmentId,status="IN_PROGRESS";
        public Instant expiresAt,submittedAt;
        public int flags,score,total;
    }
    @Entity(name="LearningAnswer") @Table(name="cc_learning_answers",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","attemptId","questionId"}))
    public static class Answer extends ScopedRecord {
        public String attemptId,questionId;
        @Column(length=2000) public String answer;
        public int marks;
    }
    @Entity(name="AssessmentFlag") @Table(name="cc_assessment_flags")
    public static class Flag extends ScopedRecord {
        public String attemptId,reason;
    }
}
