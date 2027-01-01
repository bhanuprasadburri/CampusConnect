package com.campusconnect.campus;
import com.campusconnect.campus.CampusRecords.ScopedRecord;
import jakarta.persistence.*;
import java.time.*;
import java.math.BigDecimal;

public final class AdvancedRecords {
    @Entity(name="ProjectMilestone") @Table(name="cc_project_milestones")
    public static class Milestone extends ScopedRecord {
        public String projectId,title,status="OPEN";
        @Column(length=4000) public String description;
        public LocalDate dueDate;
        @Column(length=2000) public String evidence,remarks;
    }
    @Entity(name="ProjectUpdate") @Table(name="cc_project_updates")
    public static class Update extends ScopedRecord {
        public String projectId,authorId;
        public int progress;
        @Column(length=4000) public String updateText;
    }
    @Entity(name="ProjectShowcase") @Table(name="cc_project_showcase",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","projectId"}))
    public static class Showcase extends ScopedRecord {
        public String projectId,category;
    }
    @Entity(name="StudentPromotion") @Table(name="cc_student_promotions",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","studentId","academicYear"}))
    public static class Promotion extends ScopedRecord {
        public String studentId,academicYear,decision,reviewReference;
        public int fromSemester,toSemester,fromYear,toYear;
    }
    @Entity(name="OutcomeDefinition") @Table(name="cc_outcomes",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","subjectId","code"}))
    public static class Outcome extends ScopedRecord {
        public String subjectId,code,programOutcome;
        @Column(length=2000) public String description;
        public BigDecimal threshold;
    }
    @Entity(name="OutcomeEvidence") @Table(name="cc_outcome_evidence",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","outcomeId","studentId","assessmentRef"}))
    public static class Evidence extends ScopedRecord {
        public String outcomeId,studentId,assessmentRef;
        public BigDecimal earned,possible;
    }
    @Entity(name="PayrollExportEntry") @Table(name="cc_payroll_entries",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","staffId","month"}))
    public static class Payroll extends ScopedRecord {
        public String staffId,month,status="DRAFT";
        public BigDecimal gross,deductions;
        public String reference;
    }
}
