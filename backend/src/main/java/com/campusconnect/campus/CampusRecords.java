package com.campusconnect.campus;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.*;

/** Campus extensions have separate, typed tables and an explicit institution boundary. */
public final class CampusRecords {
    private CampusRecords() {}
    @MappedSuperclass
    public abstract static class ScopedRecord {
        @Id @GeneratedValue(strategy=GenerationType.UUID) public String id;
        @Column(nullable=false,updatable=false) public String institutionId;
        @Column(nullable=false,updatable=false) public Instant createdAt=Instant.now();
    }
    @Entity(name="AdmissionApplication") @Table(name="cc_admissions",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","email","intake"}))
    public static class Admission extends ScopedRecord {
        @Column(nullable=false) public String name;
        @Column(nullable=false) public String email;
        public String phone;
        public String program;
        public String department;
        public String intake;
        @Column(precision=5,scale=2) public BigDecimal merit;
        public String category;
        @Column(length=600) public String documentReference;
        @Column(nullable=false,length=64) public String trackingHash;
        public String status="SUBMITTED";
        @Column(length=2000) public String remarks;
        public String studentId;
    }
    @Entity(name="AdmissionIntake") @Table(name="cc_admission_intakes",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","intake","department"}))
    public static class Intake extends ScopedRecord {
        public String intake;
        public String department;
        public String program;
        public int seats;
        public BigDecimal minimumMerit;
        public boolean open=true;
    }
    @Entity(name="LibraryBook") @Table(name="cc_library_books",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","isbn"}))
    public static class Book extends ScopedRecord {
        public String isbn, title, author, category;
        public int copies;
        @Column(length=600) public String resourceUrl;
    }
    @Entity(name="LibraryLoan") @Table(name="cc_library_loans")
    public static class Loan extends ScopedRecord {
        public String bookId, studentId;
        public String status="RESERVED";
        public LocalDate issueDate, dueDate, returnDate;
        public int renewals;
        public String feeId;
    }
    @Entity(name="HostelRoom") @Table(name="cc_hostel_rooms",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","hostel","room"}))
    public static class Room extends ScopedRecord {
        public String hostel, room;
        public int capacity;
        public BigDecimal fee;
    }
    @Entity(name="HostelAllocation") @Table(name="cc_hostel_allocations")
    public static class HostelAllocation extends ScopedRecord {
        public String roomId, studentId, feeId;
        public LocalDate startDate, endDate;
        public boolean active=true;
    }
    @Entity(name="HostelRequest") @Table(name="cc_hostel_requests")
    public static class HostelRequest extends ScopedRecord {
        public String studentId, category, status="PENDING";
        @Column(length=2000) public String reason, remarks;
        public LocalDate fromDate, toDate;
    }
    @Entity(name="TransportRoute") @Table(name="cc_transport_routes")
    public static class Route extends ScopedRecord {
        public String name, vehicle, driver;
        @Column(length=2000) public String stops;
        public BigDecimal fee;
        public Double latitude, longitude;
        public Instant locationAt;
        @Column(length=400) public String alert;
    }
    @Entity(name="TransportAllocation") @Table(name="cc_transport_allocations")
    public static class TransportAllocation extends ScopedRecord {
        public String routeId, studentId, stop, feeId;
        public boolean active=true;
    }
    @Entity(name="CampusEvent") @Table(name="cc_events")
    public static class Event extends ScopedRecord {
        public String title, category, venue, department;
        @Column(length=4000) public String description;
        public LocalDateTime startsAt, endsAt;
        public int capacity;
        public boolean published=true;
    }
    @Entity(name="EventRegistration") @Table(name="cc_event_registrations",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","eventId","userId"}))
    public static class Registration extends ScopedRecord {
        public String eventId, userId;
        public boolean active=true;
    }
    @Entity(name="CampusGrievance") @Table(name="cc_grievances")
    public static class Grievance extends ScopedRecord {
        public String userId, category, status="OPEN", assignedRole;
        public boolean confidential;
        @Column(length=4000) public String description;
        @Column(length=2000) public String response;
        public Instant dueAt;
    }
    @Entity(name="AlumniProfile") @Table(name="cc_alumni_profiles",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","userId"}))
    public static class AlumniProfile extends ScopedRecord {
        public String userId, name, department, company, role;
        public Integer graduationYear;
        public boolean verified, mentoring;
    }
    @Entity(name="AlumniMentoring") @Table(name="cc_alumni_mentoring")
    public static class Mentoring extends ScopedRecord {
        public String alumniId, studentId, status="REQUESTED";
        @Column(length=2000) public String message, response;
    }
    @Entity(name="AlumniReferral") @Table(name="cc_alumni_referrals")
    public static class Referral extends ScopedRecord {
        public String alumniId, title, company;
        @Column(length=1000) public String url;
        @Column(length=2000) public String details;
        public boolean published;
    }
    @Entity(name="StaffLeave") @Table(name="cc_staff_leave")
    public static class Leave extends ScopedRecord {
        public String userId, department, category, status="PENDING_HOD";
        @Column(length=2000) public String reason, remarks;
        public LocalDate fromDate,toDate;
    }
    @Entity(name="RecruiterCompany") @Table(name="cc_recruiter_companies",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","ownerId"}))
    public static class Company extends ScopedRecord {
        public String ownerId, name, industry, website, status="PENDING";
        @Column(length=2000) public String description;
    }
    @Entity(name="RecruiterJob") @Table(name="cc_recruiter_jobs")
    public static class Job extends ScopedRecord {
        public String companyId, title, location, packageLpa, branches, status="PENDING", driveId;
        public BigDecimal minCgpa;
        public LocalDate deadline;
        @Column(length=4000) public String description;
    }
    @Entity(name="ScheduledExam") @Table(name="cc_exam_schedules")
    public static class Exam extends ScopedRecord {
        public String subjectId, subject, department, title, type, room, section;
        public Integer semester;
        public LocalDateTime startsAt, endsAt;
        public boolean published=true;
    }
    @Entity(name="ExamSeat") @Table(name="cc_exam_seats",uniqueConstraints={@UniqueConstraint(columnNames={"institutionId","examId","studentId"}),@UniqueConstraint(columnNames={"institutionId","examId","room","seat"})})
    public static class Seat extends ScopedRecord {
        public String examId, studentId, room, seat;
        public String building, floor;
        @Column(length=2000) public String instructions;
    }
    @Entity(name="ExamRevaluation") @Table(name="cc_exam_revaluations",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","studentId","resultId"}))
    public static class Revaluation extends ScopedRecord {
        public String studentId,resultId,status="REQUESTED",feeId;
        @Column(length=2000) public String reason, remarks;
    }
    @Entity(name="CampusCertificate") @Table(name="cc_certificates",uniqueConstraints=@UniqueConstraint(columnNames={"institutionId","requestId"}))
    public static class Certificate extends ScopedRecord {
        public String requestId,studentId,category,verificationCode,issuedBy;
        public boolean revoked;
    }
}
