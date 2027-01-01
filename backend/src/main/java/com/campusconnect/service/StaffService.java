package com.campusconnect.service;

import com.campusconnect.model.*;
import com.campusconnect.repository.*;
import com.campusconnect.exception.BadRequestException;
import com.campusconnect.exception.ResourceNotFoundException;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service @RequiredArgsConstructor
public class StaffService {
    private final AuthService auth;
    private final UserRepository users;
    private final StudentProfileRepository students;
    private final SubjectRepository subjects;
    private final AttendanceRecordRepository attendance;
    private final TimetableSlotRepository timetable;
    private final NoticeRepository notices;
    private final NotificationRepository notifications;
    private final PlacementDriveRepository drives;
    private final PlacementApplicationRepository applications;
    private final ServiceRequestRepository requests;
    private final AssignmentSubmissionRepository submissions;
    private final AuditEventRepository audits;
    private final ProjectRepository projects;
    private final ExamResultRepository exams;
    private final PasswordEncoder passwords;

    public record AttendanceInput(@NotBlank String studentId, @NotBlank String subjectId, @NotNull LocalDate date,
        @Min(1) @Max(12) int period, @NotNull AttendanceStatus status) {}
    public record NoticeInput(@NotBlank @Size(max=180) String title, @NotBlank @Size(max=4000) String content,
        @Pattern(regexp="GENERAL|ACADEMIC|EXAMINATION|PLACEMENT|EVENT") @NotNull String category,
        @Pattern(regexp="NORMAL|HIGH|URGENT") @NotNull String priority, @Size(max=120) String department,
        @Min(1) @Max(6) Integer year, LocalDateTime expiresAt) {}
    public record DriveInput(@NotBlank @Size(max=150) String company, @NotBlank @Size(max=150) String role,
        @NotBlank @Size(max=100) String packageLpa, @NotNull @DecimalMin("0") @DecimalMax("10") BigDecimal minCgpa,
        @NotBlank @Size(max=255) String branches, @NotNull @FutureOrPresent LocalDate deadline, @Size(max=4000) String description) {}
    public record StatusInput(@NotBlank String status, @Size(max=1000) String remarks) {}
    public record MarksInput(@NotBlank String studentId,@NotBlank String subjectId,@NotBlank @Size(max=150) String examSession,
        @NotNull @DecimalMin("0") @DecimalMax("30") BigDecimal internalMarks,
        @NotNull @DecimalMin("0") @DecimalMax("70") BigDecimal externalMarks) {}
    public record GradeInput(@NotNull @DecimalMin("0") BigDecimal marks) {}
    public record WardInput(@NotBlank String studentId, @NotBlank @Email String guardianEmail) {}
    public record StaffInput(@NotBlank @Size(max=80) String username, @NotBlank @Email @Size(max=254) String email,
        @NotBlank @Size(min=12,max=72) String password, @NotNull Role role, String department, String section,
        Integer semester, String subjectId) {}
    public record SlotInput(@NotBlank String subjectId, @NotBlank String section, @NotBlank String day,
        @NotNull LocalTime start, @NotNull LocalTime end, @NotBlank @Size(max=100) String room) {}

    private boolean role(User actor, Role... roles) { return Arrays.asList(roles).contains(actor.getRole()); }
    private void require(User actor, Role... roles) {
        if (!role(actor, roles)) throw new AccessDeniedException("Insufficient permissions");
    }
    private boolean sameInstitution(User a, String institution) { return a.getInstitutionId().equals(institution); }
    private boolean hasStudent(User a, StudentProfile s) {
        if (!sameInstitution(a,s.getInstitutionId())) return false;
        if (role(a, Role.ROLE_FACULTY, Role.ROLE_COORDINATOR))
            return Objects.equals(a.getDepartment(),s.getDepartment()) && Objects.equals(a.getSection(),s.getSection()) && Objects.equals(a.getSemester(),s.getCurrentSemester());
        if (role(a,Role.ROLE_HOD)) return Objects.equals(a.getDepartment(),s.getDepartment());
        return role(a,Role.ROLE_ADMIN,Role.ROLE_PRINCIPAL,Role.ROLE_MANAGEMENT,Role.ROLE_PLACEMENT,Role.ROLE_EXAMINATION);
    }
    private boolean hasSubject(User a, Subject s) {
        if (!sameInstitution(a,s.getInstitutionId())) return false;
        if (role(a, Role.ROLE_FACULTY)) return s.getId().equals(a.getAssignedSubjectId()) && Objects.equals(a.getDepartment(),s.getDepartment()) && Objects.equals(a.getSemester(),s.getSemester());
        if (role(a,Role.ROLE_COORDINATOR)) return Objects.equals(a.getDepartment(),s.getDepartment()) && Objects.equals(a.getSemester(),s.getSemester());
        if (role(a,Role.ROLE_HOD)) return Objects.equals(a.getDepartment(),s.getDepartment());
        return role(a,Role.ROLE_ADMIN,Role.ROLE_PRINCIPAL,Role.ROLE_MANAGEMENT,Role.ROLE_EXAMINATION);
    }
    private StudentProfile student(User a,String id) { return students.findById(id).filter(s->hasStudent(a,s)).orElseThrow(()->new ResourceNotFoundException("Student not in your scope")); }
    private Subject subject(User a,String id) { return subjects.findById(id).filter(s->hasSubject(a,s)).orElseThrow(()->new ResourceNotFoundException("Subject not in your scope")); }
    private static String val(String s) { return s == null ? "" : s; }
    private Map<String,Object> row(Object... pairs) {
        Map<String,Object> data = new LinkedHashMap<>();
        for (int i=0;i<pairs.length;i+=2) data.put((String)pairs[i],pairs[i+1]);
        return data;
    }
    private void audit(User a,String action,String id,String detail) {
        audits.save(AuditEvent.builder().institutionId(a.getInstitutionId()).actor(a.getUsername()).action(action).entityId(id).detail(detail).build());
    }
    private void notify(User u,String title,String message,String category,String action) {
        notifications.save(Notification.builder().user(u).title(title).message(message).category(category).actionUrl(action).build());
    }
    private List<StudentProfile> scopedStudents(User a) { return students.findByInstitutionId(a.getInstitutionId()).stream().filter(s->hasStudent(a,s)).toList(); }
    private Map<String,Object> studentRow(StudentProfile s) {
        long total=attendance.countByStudent(s);
        long present=attendance.findByStudentOrderBySessionDateDescPeriodNumberAsc(s).stream().filter(r->r.getStatus()==AttendanceStatus.PRESENT).count();
        return row("id",s.getId(),"name",s.getFirstName()+" "+s.getLastName(),"rollNo",s.getRollNo(),"department",s.getDepartment(),"section",s.getSection(),"semester",s.getCurrentSemester(),"cgpa",s.getCgpa(),"attendance",total==0?null:Math.round(present*1000.0/total)/10.0);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> overview(String username) {
        User a=auth.getAuthenticatedUser(username);
        List<StudentProfile> scope=scopedStudents(a);
        boolean leadership=role(a,Role.ROLE_PRINCIPAL,Role.ROLE_MANAGEMENT);
        var studentRows=scope.stream().map(this::studentRow).toList();
        var scopedSubjects=subjects.findByInstitutionId(a.getInstitutionId()).stream().filter(s->hasSubject(a,s)).toList();
        var driveRows=drives.findByInstitutionIdOrderByDeadlineAsc(a.getInstitutionId());
        List<Map<String,Object>> noticeRows=notices.findByInstitutionIdOrderByPublishedAtDesc(a.getInstitutionId()).stream()
            .filter(n->n.getTargetDept()==null || role(a,Role.ROLE_ADMIN,Role.ROLE_PRINCIPAL,Role.ROLE_MANAGEMENT) || Objects.equals(n.getTargetDept(),a.getDepartment()))
            .map(n->row("id",n.getId(),"title",n.getTitle(),"content",n.getContent(),"category",n.getCategory(),"priority",n.getPriority(),"department",n.getTargetDept(),"publishedAt",n.getPublishedAt())).toList();
        var departments=scope.stream().map(StudentProfile::getDepartment).distinct().sorted().map(d->row("name",d,"students",scope.stream().filter(s->s.getDepartment().equals(d)).count())).toList();
        Map<String,Object> data=row("role",a.getRole(),"department",a.getDepartment(),"section",a.getSection(),
            "metrics",row("students",scope.size(),"subjects",scopedSubjects.size(),"atRisk",studentRows.stream().filter(s->s.get("attendance") instanceof Double n && n<75).count(),"notices",noticeRows.size()),
            "departments",departments,"students",leadership?List.of():studentRows,"subjects",scopedSubjects.stream().map(s->row("id",s.getId(),"name",s.getName(),"code",s.getCode(),"department",s.getDepartment(),"semester",s.getSemester())).toList(),
            "notices",noticeRows);
        if (role(a,Role.ROLE_ADMIN,Role.ROLE_PLACEMENT,Role.ROLE_PRINCIPAL,Role.ROLE_MANAGEMENT)) data.put("drives",driveRows);
        if (role(a,Role.ROLE_ADMIN,Role.ROLE_PLACEMENT)) data.put("applications",applications.findByDriveInstitutionId(a.getInstitutionId()).stream().filter(x->hasStudent(a,x.getStudent())).map(x->row("id",x.getId(),"student",x.getStudent().getRollNo(),"company",x.getDrive().getCompanyName(),"role",x.getDrive().getJobRole(),"status",x.getStatus(),"remarks",x.getRemarks())).toList());
        if (role(a,Role.ROLE_ADMIN,Role.ROLE_HOD)) data.put("requests",requests.findByStudentInstitutionIdOrderByCreatedAtDesc(a.getInstitutionId()).stream().filter(x->hasStudent(a,x.getStudent())).map(x->row("id",x.getId(),"student",x.getStudent().getRollNo(),"type",x.getRequestType(),"description",x.getDescription(),"status",x.getStatus())).toList());
        if (role(a,Role.ROLE_FACULTY)) data.put("submissions",submissions.findByAssignmentSubjectInstitutionId(a.getInstitutionId()).stream().filter(x->hasStudent(a,x.getStudent())&&hasSubject(a,x.getAssignment().getSubject())).map(x->row("id",x.getId(),"student",x.getStudent().getRollNo(),"title",x.getAssignment().getTitle(),"fileUrl",x.getFileUrl(),"status",x.getStatus(),"marks",x.getMarksObtained(),"max",x.getAssignment().getMaxMarks())).toList());
        if (role(a,Role.ROLE_ADMIN,Role.ROLE_HOD,Role.ROLE_COORDINATOR,Role.ROLE_FACULTY)) data.put("timetable",timetable.findByInstitutionId(a.getInstitutionId()).stream().filter(t->t.getSubject()!=null&&hasSubject(a,t.getSubject())&&(!role(a,Role.ROLE_FACULTY,Role.ROLE_COORDINATOR)||Objects.equals(a.getSection(),t.getSection()))).map(t->row("id",t.getId(),"day",t.getDayOfWeek(),"start",t.getStartTime(),"end",t.getEndTime(),"subject",t.getSubjectName(),"section",t.getSection(),"room",t.getRoomNumber(),"faculty",t.getFacultyName())).toList());
        if(role(a,Role.ROLE_FACULTY,Role.ROLE_COORDINATOR,Role.ROLE_HOD,Role.ROLE_ADMIN,Role.ROLE_PRINCIPAL,Role.ROLE_MANAGEMENT))
            data.put("projects",projects.findByInstitutionIdOrderByCreatedAtDesc(a.getInstitutionId()).stream().filter(p -> hasStudent(a,p.getStudent()) && (!role(a,Role.ROLE_FACULTY)||a.getId().equals(p.getGuideUserId())) && (!leadership||p.getStatus()==ProjectStatus.APPROVED))
                .map(p->row("id",p.getId(),"title",p.getTitle(),"domain",p.getDomain(),"student",p.getStudent().getRollNo(),"guide",p.getGuideName(),"status",p.getStatus(),"remarks",p.getReviewRemarks())).toList());
        if(role(a,Role.ROLE_EXAMINATION,Role.ROLE_ADMIN))
            data.put("marks",exams.findByStudentInstitutionId(a.getInstitutionId()).stream().map(e->row("id",e.getId(),"student",e.getStudent().getRollNo(),"subject",e.getSubject().getCode(),"session",e.getExamSession(),"internal",e.getInternalMarks(),"external",e.getExternalMarks(),"total",e.getTotalMarks(),"status",Boolean.TRUE.equals(e.getIsPublished())?"PUBLISHED":"AWAITING_VERIFICATION","enteredBy",e.getEnteredBy())).toList());
        if (role(a,Role.ROLE_ADMIN)) {
            data.put("users",users.findByInstitutionId(a.getInstitutionId()).stream().map(u->row("id",u.getId(),"username",u.getUsername(),"email",u.getEmail(),"role",u.getRole(),"status",u.getStatus())).toList());
            data.put("audit",audits.findTop100ByInstitutionIdOrderByCreatedAtDesc(a.getInstitutionId()));
        }
        return data;
    }

    @Transactional
    public void markAttendance(String username,AttendanceInput i) {
        User a=auth.getAuthenticatedUser(username); require(a,Role.ROLE_FACULTY,Role.ROLE_HOD);
        StudentProfile s=student(a,i.studentId()); Subject sub=subject(a,i.subjectId());
        if (!s.getDepartment().equals(sub.getDepartment())||!s.getCurrentSemester().equals(sub.getSemester())) throw new BadRequestException("Student and subject must belong to the same class");
        if (i.date().isAfter(LocalDate.now()) || i.date().isBefore(LocalDate.now().minusYears(1))) throw new BadRequestException("Invalid attendance date");
        var existing=attendance.findByStudentAndSubjectAndSessionDateAndPeriodNumber(s,sub,i.date(),i.period());
        if (role(a,Role.ROLE_FACULTY) && (i.date().isBefore(LocalDate.now().minusDays(1)) || existing.filter(r->r.getCreatedAt().isBefore(LocalDateTime.now().minusHours(24))).isPresent()))
            throw new BadRequestException("Records older than 24 hours require HOD review");
        AttendanceRecord r=existing.orElseGet(()->AttendanceRecord.builder().student(s).subject(sub).sessionDate(i.date()).periodNumber(i.period()).build());
        String before=String.valueOf(r.getStatus()); r.setStatus(i.status());r.setRemarks("Recorded by staff");
        attendance.saveAndFlush(r); audit(a,"ATTENDANCE",r.getId(),before+" → "+i.status());
    }

    @Transactional
    public void publishNotice(String username,NoticeInput i) {
        User a=auth.getAuthenticatedUser(username); require(a,Role.ROLE_ADMIN,Role.ROLE_PRINCIPAL,Role.ROLE_HOD);
        String dept=role(a,Role.ROLE_HOD)?a.getDepartment():i.department();
        if (role(a,Role.ROLE_HOD) && (dept==null||dept.isBlank())) throw new AccessDeniedException("No department assigned");
        if (dept!=null&&dept.isBlank()) dept=null;
        if (i.expiresAt()!=null&&!i.expiresAt().isAfter(LocalDateTime.now())) throw new BadRequestException("Expiry must be in the future");
        Notice n=notices.save(Notice.builder().institutionId(a.getInstitutionId()).title(i.title()).content(i.content()).category(i.category()).priority(i.priority()).targetDept(dept).targetYear(i.year()).expiresAt(i.expiresAt()).build());
        for(StudentProfile s:students.findByInstitutionId(a.getInstitutionId())) if((dept==null||dept.equals(s.getDepartment()))&&(i.year()==null||i.year().equals(s.getCurrentYear()))) notify(s.getUser(),i.title(),i.content(),"NOTICE","/notices");
        audit(a,"NOTICE_PUBLISHED",n.getId(),i.title());
    }

    @Transactional
    public void addDrive(String username,DriveInput i) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_ADMIN,Role.ROLE_PLACEMENT);
        PlacementDrive d=drives.save(PlacementDrive.builder().institutionId(a.getInstitutionId()).companyName(i.company()).jobRole(i.role()).packageLpa(i.packageLpa()).minCgpa(i.minCgpa()).eligibleBranches(i.branches()).deadline(i.deadline()).description(i.description()).build());
        audit(a,"DRIVE_CREATED",d.getId(),i.company()+" / "+i.role());
    }
    @Transactional
    public void updateApplication(String username,String id,StatusInput i) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_PLACEMENT,Role.ROLE_ADMIN);
        var app=applications.findById(id).filter(x->sameInstitution(a,x.getDrive().getInstitutionId())&&hasStudent(a,x.getStudent())).orElseThrow(()->new ResourceNotFoundException("Application not found"));
        var allowed=Map.of("APPLIED",List.of("SHORTLISTED","REJECTED"),"SHORTLISTED",List.of("INTERVIEW_SCHEDULED","REJECTED"),"INTERVIEW_SCHEDULED",List.of("OFFERED","REJECTED"));
        if(!allowed.getOrDefault(app.getStatus(),List.of()).contains(i.status())) throw new BadRequestException("Invalid application status transition");
        String before=app.getStatus();app.setStatus(i.status());app.setRemarks(i.remarks());applications.save(app);
        notify(app.getStudent().getUser(),"Application updated",app.getDrive().getCompanyName()+": "+i.status(),"PLACEMENT","/placements");
        audit(a,"APPLICATION_STATUS",id,before+" → "+i.status());
    }

    @Transactional
    public void resolveRequest(String username,String id,StatusInput i) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_ADMIN,Role.ROLE_HOD);
        var r=requests.findById(id).filter(x->hasStudent(a,x.getStudent())).orElseThrow(()->new ResourceNotFoundException("Request not found"));
        if (!List.of("PENDING","IN_REVIEW").contains(r.getStatus()) || !List.of("IN_REVIEW","RESOLVED","REJECTED").contains(i.status())) throw new BadRequestException("Invalid request status transition");
        if (i.remarks()==null||i.remarks().isBlank()) throw new BadRequestException("Resolution remarks are required");
        String before=r.getStatus();r.setStatus(i.status());r.setResolutionRemarks(i.remarks());if(!"IN_REVIEW".equals(i.status()))r.setResolvedAt(LocalDateTime.now());requests.save(r);
        notify(r.getStudent().getUser(),"Service request updated",r.getRequestType()+": "+i.status(),"SERVICE","/services");
        audit(a,"REQUEST_STATUS",id,before+" → "+i.status());
    }

    @Transactional
    public void grade(String username,String id,GradeInput i) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_FACULTY);
        var sub=submissions.findById(id).filter(x->hasStudent(a,x.getStudent())&&hasSubject(a,x.getAssignment().getSubject())).orElseThrow(()->new ResourceNotFoundException("Submission not in your scope"));
        if (i.marks().compareTo(BigDecimal.valueOf(sub.getAssignment().getMaxMarks()))>0)throw new BadRequestException("Marks exceed assignment maximum");
        String before=String.valueOf(sub.getMarksObtained());sub.setMarksObtained(i.marks());sub.setStatus("GRADED");submissions.save(sub);
        notify(sub.getStudent().getUser(),"Assignment graded",sub.getAssignment().getTitle(),"ASSIGNMENT","/assignments");
        audit(a,"ASSIGNMENT_GRADED",id,before+" → "+i.marks());
    }

    @Transactional
    public void linkWard(String username,WardInput i) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_ADMIN);
        StudentProfile s=student(a,i.studentId());
        var parent=users.findByEmail(i.guardianEmail()).filter(u->sameInstitution(a,u.getInstitutionId())&&u.getRole()==Role.ROLE_PARENT&&"ACTIVE".equals(u.getStatus())).orElseThrow(()->new BadRequestException("An active parent account in this institution is required"));
        s.setGuardianEmail(parent.getEmail());students.save(s);audit(a,"WARD_LINK_VERIFIED",s.getId(),"Parent account "+parent.getId());
    }

    @Transactional
    public void createAccount(String username,StaffInput i) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_ADMIN);
        if (!List.of(Role.ROLE_FACULTY,Role.ROLE_COORDINATOR,Role.ROLE_HOD,Role.ROLE_PARENT,Role.ROLE_PLACEMENT,Role.ROLE_EXAMINATION,Role.ROLE_ADMISSIONS,Role.ROLE_LIBRARIAN,Role.ROLE_WARDEN,Role.ROLE_TRANSPORT,Role.ROLE_INSTRUCTOR,Role.ROLE_ALUMNI,Role.ROLE_RECRUITER,Role.ROLE_SYSTEM_ADMIN).contains(i.role())) throw new BadRequestException("Account role cannot be provisioned here");
        if (users.findByUsernameOrEmail(i.username(),i.username()).isPresent() || users.findByUsernameOrEmail(i.email(),i.email()).isPresent()) throw new BadRequestException("Username or email already exists");
        if (List.of(Role.ROLE_FACULTY,Role.ROLE_COORDINATOR,Role.ROLE_HOD).contains(i.role()) && (i.department()==null||i.department().isBlank()))throw new BadRequestException("Department is required");
        if(List.of(Role.ROLE_FACULTY,Role.ROLE_COORDINATOR).contains(i.role())&&(i.section()==null||i.section().isBlank()||i.semester()==null||i.semester()<1||i.semester()>12))throw new BadRequestException("Section and semester are required");
        if(i.role()==Role.ROLE_FACULTY) {
            Subject s=subjects.findById(val(i.subjectId())).filter(x->sameInstitution(a,x.getInstitutionId())).orElseThrow(()->new BadRequestException("An assigned subject is required"));
            if(!Objects.equals(s.getDepartment(),i.department())||!Objects.equals(s.getSemester(),i.semester()))throw new BadRequestException("Subject must match department and semester");
        }
        var u=users.save(User.builder().institutionId(a.getInstitutionId()).username(i.username()).email(i.email()).passwordHash(passwords.encode(i.password())).role(i.role()).department(i.department()).section(i.section()).semester(i.semester()).assignedSubjectId(i.subjectId()).build());
        audit(a,"ACCOUNT_CREATED",u.getId(),i.role().name());
    }

    @Transactional
    public void reviewProject(String username,String id,StatusInput i) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_FACULTY,Role.ROLE_COORDINATOR,Role.ROLE_HOD);
        Project p=projects.findById(id).filter(x->sameInstitution(a,x.getInstitutionId())&&hasStudent(a,x.getStudent())&&(!role(a,Role.ROLE_FACULTY)||a.getId().equals(x.getGuideUserId()))).orElseThrow(()->new ResourceNotFoundException("Project not in your scope"));
        if(i.remarks()==null||i.remarks().isBlank())throw new BadRequestException("Review remarks are required");
        ProjectStatus before=p.getStatus(),next=null;
        boolean canReview=(role(a,Role.ROLE_FACULTY)&&before==ProjectStatus.PROPOSED)||(role(a,Role.ROLE_COORDINATOR)&&before==ProjectStatus.FACULTY_REVIEW)||(role(a,Role.ROLE_HOD)&&List.of(ProjectStatus.HOD_REVIEW,ProjectStatus.SUBMITTED).contains(before));
        if(!canReview)throw new BadRequestException("This project is not awaiting your review");
        if("RETURN".equals(i.status()))next=before==ProjectStatus.SUBMITTED?ProjectStatus.IN_PROGRESS:ProjectStatus.PROPOSED;
        else if("APPROVE".equals(i.status()))next=switch(before){case PROPOSED->ProjectStatus.FACULTY_REVIEW;case FACULTY_REVIEW->ProjectStatus.HOD_REVIEW;case HOD_REVIEW->ProjectStatus.IN_PROGRESS;case SUBMITTED->ProjectStatus.APPROVED;default->null;};
        if(next==null)throw new BadRequestException("Invalid review decision");
        p.setStatus(next);p.setReviewRemarks(i.remarks());projects.save(p);
        notify(p.getStudent().getUser(),"Project review updated",p.getTitle()+": "+next,"PROJECT","/projects");
        audit(a,"PROJECT_REVIEW",id,before+" → "+next+"; "+i.remarks());
    }

    @Transactional
    public void enterMarks(String username,MarksInput i) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_EXAMINATION);
        StudentProfile s=student(a,i.studentId()); Subject sub=subject(a,i.subjectId());
        if(!s.getDepartment().equals(sub.getDepartment())||!s.getCurrentSemester().equals(sub.getSemester()))throw new BadRequestException("Student and subject must match");
        if(exams.existsByStudentAndSubjectAndExamSession(s,sub,i.examSession()))throw new BadRequestException("Marks already exist for this exam session");
        BigDecimal total=i.internalMarks().add(i.externalMarks());int t=total.intValue();
        String grade=t>=90?"O":t>=80?"A+":t>=70?"A":t>=60?"B+":t>=50?"B":t>=40?"C":"F";
        var e=exams.save(ExamResult.builder().student(s).subject(sub).semester(sub.getSemester()).examSession(i.examSession()).internalMarks(i.internalMarks()).externalMarks(i.externalMarks()).totalMarks(total).credits(sub.getCredits()).grade(grade).isPublished(false).enteredBy(a.getId()).build());
        audit(a,"MARKS_ENTERED",e.getId(),total.toString());
    }
    @Transactional
    public void verifyMarks(String username,String id) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_EXAMINATION);
        var e=exams.findById(id).filter(x->hasStudent(a,x.getStudent())&&sameInstitution(a,x.getSubject().getInstitutionId())).orElseThrow(()->new ResourceNotFoundException("Marks not found"));
        if(Boolean.TRUE.equals(e.getIsPublished())||e.getEnteredBy()==null||e.getEnteredBy().equals(a.getId()))throw new BadRequestException("Marks must be verified by a different examination officer");
        e.setVerifiedBy(a.getId());e.setIsPublished(true);e.setPublishedAt(LocalDateTime.now());exams.save(e);audit(a,"MARKS_VERIFIED_PUBLISHED",id,e.getTotalMarks().toString());
        notify(e.getStudent().getUser(),"Result published",e.getExamSession(),"EXAM","/academics");
    }

    private LocalTime parseTime(String value) {
        try {return LocalTime.parse(value);}catch(Exception ignored){return LocalTime.parse(value,DateTimeFormatter.ofPattern("hh:mm a",Locale.ENGLISH));}
    }
    @Transactional
    public synchronized void addSlot(String username,SlotInput i) {
        User a=auth.getAuthenticatedUser(username);require(a,Role.ROLE_HOD,Role.ROLE_ADMIN);
        Subject s=subject(a,i.subjectId());
        String day;try{day=DayOfWeek.valueOf(i.day()).name();}catch(Exception e){throw new BadRequestException("Invalid day");}
        if(!i.start().isBefore(i.end()))throw new BadRequestException("End time must be after start time");
        for(var t:timetable.findByInstitutionId(a.getInstitutionId())) if(day.equals(t.getDayOfWeek())&&i.start().isBefore(parseTime(t.getEndTime()))&&i.end().isAfter(parseTime(t.getStartTime()))) {
            boolean sameClass=Objects.equals(t.getDepartment(),s.getDepartment())&&Objects.equals(t.getSemester(),s.getSemester())&&Objects.equals(t.getSection(),i.section());
            boolean sameFaculty=s.getFacultyName()!=null&&s.getFacultyName().equals(t.getFacultyName());
            if(sameClass||sameFaculty||t.getRoomNumber().equalsIgnoreCase(i.room()))throw new BadRequestException("Conflict with "+t.getSubjectName()+" in "+t.getRoomNumber());
        }
        var t=timetable.save(TimetableSlot.builder().institutionId(a.getInstitutionId()).department(s.getDepartment()).semester(s.getSemester()).section(i.section()).dayOfWeek(day).startTime(i.start().format(DateTimeFormatter.ofPattern("hh:mm a",Locale.ENGLISH))).endTime(i.end().format(DateTimeFormatter.ofPattern("hh:mm a",Locale.ENGLISH))).subject(s).subjectName(s.getName()).roomNumber(i.room()).facultyName(s.getFacultyName()).build());
        audit(a,"TIMETABLE_CREATED",t.getId(),s.getCode()+" "+day+" "+i.start());
    }
}
