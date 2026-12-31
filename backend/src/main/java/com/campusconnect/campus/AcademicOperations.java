package com.campusconnect.campus;

import com.campusconnect.campus.CampusRecords.*;
import com.campusconnect.exception.*;
import com.campusconnect.model.*;
import com.campusconnect.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static com.campusconnect.campus.CampusSupport.*;
import static com.campusconnect.model.Role.*;

@Service @RequiredArgsConstructor
public class AcademicOperations {
    private final CampusStore db;
    private final CampusSupport auth;
    private final SubjectRepository subjects;
    private final AttendanceRecordRepository attendance;
    private final ExamResultRepository marks;
    private final ServiceRequestRepository requests;
    private final InstitutionRepository institutions;
    @Value("${app.exam.min-attendance:75}") private int minimumAttendance;
    @Value("${app.exam.revaluation-fee:500}") private BigDecimal revaluationFee;
    private boolean eligible(StudentProfile s){
        var records=attendance.findByStudentOrderBySessionDateDescPeriodNumberAsc(s);
        if(records.isEmpty())return false;
        long present=records.stream().filter(r->r.getStatus()==AttendanceStatus.PRESENT).count();
        return 100.0*present/records.size()>=minimumAttendance&&auth.fees.findByStudentOrderByDueDateAsc(s).stream().anyMatch(f->f.getCategory().toLowerCase(Locale.ROOT).contains("examination")&&"PAID".equals(f.getStatus()))
            &&auth.fees.findByStudentOrderByDueDateAsc(s).stream().noneMatch(f->f.getCategory().toLowerCase(Locale.ROOT).contains("examination")&&!"PAID".equals(f.getStatus()));
    }
    private boolean examFor(Exam e,StudentProfile s){return Objects.equals(e.department,s.getDepartment())&&Objects.equals(e.semester,s.getCurrentSemester())&&(e.section==null||e.section.equals(s.getSection()));}
    @Transactional(readOnly=true)
    public Map<String,Object> overview(String username,String module){
        User a=auth.actor(username);String inst=a.getInstitutionId();
        boolean learner=auth.is(a,ROLE_STUDENT,ROLE_PARENT);Set<String> ward=learner?auth.wards(a):Set.of();
        return switch(module){
            case "exam-office" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_PARENT,ROLE_EXAMINATION,ROLE_ADMIN);
                var exams=db.list(Exam.class,inst);var scopes=learner?ward.stream().map(id->auth.student(a,id)).toList():List.<StudentProfile>of();
                var results=marks.findByStudentInstitutionId(inst).stream().filter(m->Boolean.TRUE.equals(m.getIsPublished())&&(!learner||ward.contains(m.getStudent().getId()))).toList();
                yield row("exams",exams.stream().filter(e->!learner||e.published&&scopes.stream().anyMatch(s->examFor(e,s))).map(e->row("id",e.id,"title",e.title,"type",e.type,"subject",e.subject,"code",subjects.findById(e.subjectId).map(Subject::getCode).orElse(""),"department",e.department,"semester",e.semester,"section",e.section,"startsAt",e.startsAt,"endsAt",e.endsAt,"room",e.room)).toList(),
                    "seats",db.list(Seat.class,inst).stream().filter(s->!learner||ward.contains(s.studentId)).map(s->row("id",s.id,"studentId",s.studentId,"examId",s.examId,"student",auth.name(a,s.studentId),"exam",exams.stream().filter(e->e.id.equals(s.examId)).findFirst().map(e->e.title).orElse("Examination"),"room",s.room,"seat",s.seat,"building",s.building,"floor",s.floor,"instructions",s.instructions,"hallTicketEligible",eligible(auth.student(a,s.studentId)))).toList(),
                    "results",results.stream().map(r->row("id",r.getId(),"student",r.getStudent().getRollNo(),"subject",r.getSubject().getName(),"total",r.getTotalMarks(),"session",r.getExamSession(),"publishedAt",r.getPublishedAt())).toList(),
                    "revaluations",db.list(Revaluation.class,inst).stream().filter(r->!learner||ward.contains(r.studentId)).map(r->row("id",r.id,"student",auth.name(a,r.studentId),"result",r.resultId,"status",r.status,"reason",r.reason,"remarks",r.remarks,"feeId",r.feeId,"paymentStatus",r.feeId==null?"NOT_REQUIRED":auth.fees.findById(r.feeId).map(FeeRecord::getStatus).orElse("UNKNOWN"))).toList(),
                    "students",learner?List.of():auth.roster(a),"subjects",learner?List.of():subjects.findByInstitutionId(inst).stream().map(s->row("id",s.getId(),"name",s.getName(),"code",s.getCode(),"department",s.getDepartment(),"semester",s.getSemester())).toList());
            }
            case "documents" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_PARENT,ROLE_ADMIN);
                yield row("certificates",db.list(Certificate.class,inst).stream().filter(c->!learner||ward.contains(c.studentId)).map(c->row("id",c.id,"student",auth.name(a,c.studentId),"name",auth.student(a,c.studentId).getFirstName()+" "+auth.student(a,c.studentId).getLastName(),"category",c.category,"verificationCode",c.verificationCode,"issuedAt",c.createdAt,"revoked",c.revoked)).toList(),
                    "requests",learner?List.of():requests.findByStudentInstitutionIdOrderByCreatedAtDesc(inst).stream().filter(r->"RESOLVED".equals(r.getStatus())&&Set.of("BONAFIDE","CERTIFICATE","TRANSCRIPT","ID_CARD","STUDENT_CERTIFICATE").contains(r.getRequestType())).map(r->row("id",r.getId(),"student",r.getStudent().getRollNo(),"type",r.getRequestType(),"status",r.getStatus())).toList());
            }
            case "finance" -> {
                auth.actor(username,ROLE_ADMIN,ROLE_PRINCIPAL,ROLE_MANAGEMENT);boolean admin=auth.is(a,ROLE_ADMIN);var records=auth.students.findByInstitutionId(inst).stream().flatMap(s->auth.fees.findByStudentOrderByDueDateAsc(s).stream()).toList();
                BigDecimal paid=records.stream().filter(f->"PAID".equals(f.getStatus())).map(FeeRecord::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add);
                BigDecimal due=records.stream().filter(f->!"PAID".equals(f.getStatus())).map(FeeRecord::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add);
                yield row("metrics",row("paid",paid,"due",due,"items",records.size()),"fees",admin?records.stream().map(f->row("id",f.getId(),"student",f.getStudent().getRollNo(),"category",f.getCategory(),"amount",f.getAmount(),"dueDate",f.getDueDate(),"status",f.getStatus(),"receipt",f.getReceiptNo())).toList():List.of(),"students",admin?auth.roster(a):List.of());
            }
            case "system" -> {
                auth.actor(username,ROLE_SYSTEM_ADMIN);
                yield row("metrics",row("accounts",auth.users.findByInstitutionId(inst).size(),"students",auth.students.findByInstitutionId(inst).size()),"roleCounts",Arrays.stream(Role.values()).map(r->row("role",r.name(),"count",auth.users.findByInstitutionId(inst).stream().filter(u->u.getRole()==r).count())).toList(),"audit",auth.audits.findTop100ByInstitutionIdOrderByCreatedAtDesc(inst).stream().map(x->row("action",x.getAction(),"createdAt",x.getCreatedAt())).toList());
            }
            default -> throw new ResourceNotFoundException("Unknown academic operation");
        };
    }
    @Transactional
    public Map<String,Object> action(String username,String module,String command,Map<String,Object>d){
        User a=auth.actor(username);String inst=a.getInstitutionId();db.lockInstitution(inst);
        String id=switch(module+"/"+command){
            case "exam-office/schedule" -> {
                auth.actor(username,ROLE_EXAMINATION);Subject s=subjects.findById(txt(d,"subjectId",80)).filter(x->x.getInstitutionId().equals(inst)).orElseThrow(()->new ResourceNotFoundException("Subject not found"));
                Exam e=new Exam();e.subjectId=s.getId();e.subject=s.getName();e.department=s.getDepartment();e.semester=s.getSemester();e.title=txt(d,"title",150);e.type=txt(d,"type",40);check(Set.of("INTERNAL","SEMESTER","PRACTICAL").contains(e.type),"Invalid examination type");e.room=txt(d,"room",100);e.section=opt(d,"section",50);e.startsAt=dateTime(d,"startsAt");e.endsAt=dateTime(d,"endsAt");check(e.startsAt.isAfter(LocalDateTime.now())&&e.endsAt.isAfter(e.startsAt),"Invalid examination times");
                check(db.list(Exam.class,inst).stream().noneMatch(x->e.startsAt.isBefore(x.endsAt)&&e.endsAt.isAfter(x.startsAt)&&(e.room.equalsIgnoreCase(x.room)||Objects.equals(e.department,x.department)&&Objects.equals(e.semester,x.semester)&&(e.section==null||x.section==null||Objects.equals(e.section,x.section)))),"Examination room or class conflict");
                yield db.add(inst,e).id;
            }
            case "exam-office/seat" -> {
                auth.actor(username,ROLE_EXAMINATION);Exam e=db.byId(Exam.class,inst,txt(d,"examId",80),true);StudentProfile s=auth.student(a,txt(d,"studentId",80));check(examFor(e,s),"Student not enrolled in this class");
                Seat x=new Seat();x.examId=e.id;x.studentId=s.getId();x.room=txt(d,"room",100);x.seat=txt(d,"seat",40);x.building=txt(d,"building",100);x.floor=txt(d,"floor",20);x.instructions=opt(d,"instructions",2000);
                check(db.list(Seat.class,inst).stream().noneMatch(y->y.examId.equals(e.id)&&(y.studentId.equals(s.getId())||y.room.equalsIgnoreCase(x.room)&&y.seat.equalsIgnoreCase(x.seat))),"Seat or student already assigned");yield db.add(inst,x).id;
            }
            case "exam-office/revaluation" -> {
                auth.actor(username,ROLE_STUDENT);StudentProfile s=auth.own(a);ExamResult r=marks.findById(txt(d,"resultId",80)).filter(x->x.getStudent().getId().equals(s.getId())&&Boolean.TRUE.equals(x.getIsPublished())).orElseThrow(()->new ResourceNotFoundException("Published result not found"));
                check(r.getPublishedAt()!=null&&!LocalDateTime.now().isAfter(r.getPublishedAt().plusDays(7))&&r.getExamSession()!=null&&r.getExamSession().toLowerCase(Locale.ROOT).contains("semester"),"Only published semester results within seven days are eligible");
                check(db.list(Revaluation.class,inst).stream().noneMatch(x->x.studentId.equals(s.getId())&&x.resultId.equals(r.getId())),"Already requested");Revaluation v=new Revaluation();v.studentId=s.getId();v.resultId=r.getId();v.reason=txt(d,"reason",2000);v.feeId=auth.charge(a,s.getId(),"Revaluation fee",revaluationFee,LocalDate.now().plusDays(7));yield db.add(inst,v).id;
            }
            case "exam-office/review-revaluation" -> {
                auth.actor(username,ROLE_EXAMINATION);Revaluation v=db.byId(Revaluation.class,inst,txt(d,"id",80),true);check(Set.of("REQUESTED","IN_REVIEW").contains(v.status),"Already completed");String next=txt(d,"status",20);check(Set.of("IN_REVIEW","COMPLETED","REJECTED").contains(next),"Invalid decision");
                if(!next.equals("REJECTED")&&v.feeId!=null)check(auth.fees.findById(v.feeId).filter(f->"PAID".equals(f.getStatus())).isPresent(),"Revaluation fee not paid");v.status=next;v.remarks=txt(d,"remarks",2000);
                // No silent mark edits: corrected marks require a separate verified examination result process.
                auth.notify(a,v.studentId,"Revaluation update",v.status,"/campus/exam-office");yield v.id;
            }
            case "documents/issue" -> {
                auth.actor(username,ROLE_ADMIN);ServiceRequest r=requests.findById(txt(d,"requestId",80)).filter(x->x.getStudent().getInstitutionId().equals(inst)&&"RESOLVED".equals(x.getStatus())&&Set.of("BONAFIDE","CERTIFICATE","STUDENT_CERTIFICATE","TRANSCRIPT","ID_CARD").contains(x.getRequestType())).orElseThrow(()->new ResourceNotFoundException("Approved document request not found"));
                check(db.list(Certificate.class,inst).stream().noneMatch(x->x.requestId.equals(r.getId())),"Certificate already issued");Certificate c=new Certificate();c.requestId=r.getId();c.studentId=r.getStudent().getId();c.category=r.getRequestType();c.verificationCode=UUID.randomUUID().toString();c.issuedBy=a.getId();auth.notify(a,c.studentId,"Document issued",c.category,"/campus/documents");yield db.add(inst,c).id;
            }
            case "documents/revoke" -> {auth.actor(username,ROLE_ADMIN);Certificate c=db.byId(Certificate.class,inst,txt(d,"id",80),true);c.revoked=true;yield c.id;}
            case "finance/charge" -> {
                auth.actor(username,ROLE_ADMIN);String studentId=auth.student(a,txt(d,"studentId",80)).getId();BigDecimal amount=decimal(d,"amount","0.01","1000000");LocalDate due=date(d,"dueDate");check(!due.isBefore(LocalDate.now()),"Due date in the past");String category=txt(d,"category",150);String fee=auth.charge(a,studentId,category,amount,due);auth.notify(a,studentId,"New fee charge",category+" · ₹"+amount,"/fees");yield fee;
            }
            default -> throw new ResourceNotFoundException("Unknown academic action");
        };db.flush();auth.audit(a,module.toUpperCase(Locale.ROOT)+"_"+command.toUpperCase(Locale.ROOT),id,"Academic workflow");return row("id",id);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> verify(String code,String verification){
        Institution i=institutions.findByCode(code).orElseThrow(()->new ResourceNotFoundException("College not found"));
        Certificate c=db.list(Certificate.class,i.getId()).stream().filter(x->x.verificationCode.equals(verification)).findFirst().orElseThrow(()->new ResourceNotFoundException("Certificate not found"));
        // Verification exposes document validity, not personal student information.
        return row("valid",!c.revoked,"institution",i.getName(),"category",c.category,"issuedAt",c.createdAt);
    }
}
