package com.campusconnect.campus;

import com.campusconnect.campus.AdvancedRecords.*;
import com.campusconnect.model.*;
import com.campusconnect.repository.*;
import com.campusconnect.exception.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;
import java.time.*;
import java.util.*;
import static com.campusconnect.campus.CampusSupport.*;
import static com.campusconnect.model.Role.*;

@Service @RequiredArgsConstructor
public class AdvancedService {
    private final CampusStore db;
    private final CampusSupport auth;
    private final ProjectRepository projects;
    private final SubjectRepository subjects;
    private final AttendanceRecordRepository attendance;
    private final ExamResultRepository exams;
    private final PasswordEncoder encoder;
    private boolean projectScope(User a,Project p){
        if(!a.getInstitutionId().equals(p.getInstitutionId()))return false;
        StudentProfile s=p.getStudent();
        return switch(a.getRole()){
            case ROLE_STUDENT -> s.getUser().getId().equals(a.getId())||p.getStatus()==ProjectStatus.APPROVED;
            case ROLE_FACULTY -> a.getId().equals(p.getGuideUserId());
            case ROLE_COORDINATOR -> Objects.equals(s.getDepartment(),a.getDepartment())&&Objects.equals(s.getSection(),a.getSection())&&Objects.equals(s.getCurrentSemester(),a.getSemester());
            case ROLE_HOD -> Objects.equals(s.getDepartment(),a.getDepartment());
            case ROLE_ADMIN -> true;
            case ROLE_PRINCIPAL,ROLE_MANAGEMENT -> p.getStatus()==ProjectStatus.APPROVED;
            default -> false;
        };
    }
    private Project project(User a,String id){return projects.findById(id).filter(p->projectScope(a,p)).orElseThrow(()->new ResourceNotFoundException("Project not found"));}
    private boolean subjectScope(User a,Subject s){return a.getInstitutionId().equals(s.getInstitutionId())&&(auth.is(a,ROLE_ADMIN,ROLE_PRINCIPAL,ROLE_MANAGEMENT)||auth.is(a,ROLE_HOD)&&Objects.equals(a.getDepartment(),s.getDepartment())||auth.is(a,ROLE_FACULTY)&&Objects.equals(a.getAssignedSubjectId(),s.getId()));}
    @Transactional(readOnly=true)
    public Map<String,Object> overview(String username,String module){
        User a=auth.actor(username);String inst=a.getInstitutionId();
        return switch(module){
            case "project-progress" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_FACULTY,ROLE_COORDINATOR,ROLE_HOD,ROLE_ADMIN,ROLE_PRINCIPAL,ROLE_MANAGEMENT);
                List<Project> ps=projects.findByInstitutionIdOrderByCreatedAtDesc(inst).stream().filter(p->projectScope(a,p)).toList();
                Set<String> privateIds=new HashSet<>();ps.stream().filter(p->!auth.is(a,ROLE_STUDENT)||p.getStudent().getUser().getId().equals(a.getId())).forEach(p->privateIds.add(p.getId()));
                yield row("projects",ps.stream().map(p->row("id",p.getId(),"title",p.getTitle(),"domain",p.getDomain(),"status",p.getStatus(),"guide",p.getGuideName(),"department",p.getStudent().getDepartment(),"own",p.getStudent().getUser().getId().equals(a.getId()),"github",p.getStatus()==ProjectStatus.APPROVED?p.getGithubUrl():null,"demo",p.getStatus()==ProjectStatus.APPROVED?p.getDemoUrl():null)).toList(),
                    "milestones",db.list(Milestone.class,inst).stream().filter(m->privateIds.contains(m.projectId)).map(m->row("id",m.id,"project",ps.stream().filter(p->p.getId().equals(m.projectId)).findFirst().map(Project::getTitle).orElse("Project"),"title",m.title,"description",m.description,"dueDate",m.dueDate,"status",m.status,"evidence",m.evidence,"remarks",m.remarks)).toList(),
                    "updates",db.list(Update.class,inst).stream().filter(u->privateIds.contains(u.projectId)).map(u->row("id",u.id,"project",ps.stream().filter(p->p.getId().equals(u.projectId)).findFirst().map(Project::getTitle).orElse("Project"),"progress",u.progress,"updateText",u.updateText,"createdAt",u.createdAt)).toList(),
                    "showcase",db.list(Showcase.class,inst).stream().filter(s->ps.stream().anyMatch(p->p.getId().equals(s.projectId)&&p.getStatus()==ProjectStatus.APPROVED)).map(s->row("id",s.id,"category",s.category,"project",ps.stream().filter(p->p.getId().equals(s.projectId)).findFirst().map(Project::getTitle).orElse("Project"))).toList());
            }
            case "master-data" -> {
                auth.actor(username,ROLE_ADMIN);
                yield row("students",auth.students.findByInstitutionId(inst).stream().map(s->row("id",s.getId(),"roll",s.getRollNo(),"name",s.getFirstName()+" "+s.getLastName(),"department",s.getDepartment(),"semester",s.getCurrentSemester(),"year",s.getCurrentYear(),"section",s.getSection(),"program",s.getProgram())).toList(),
                    "promotions",db.list(Promotion.class,inst).stream().map(p->row("id",p.id,"student",auth.name(a,p.studentId),"academicYear",p.academicYear,"decision",p.decision,"fromSemester",p.fromSemester,"toSemester",p.toSemester,"reviewReference",p.reviewReference)).toList());
            }
            case "accreditation" -> {
                auth.actor(username,ROLE_FACULTY,ROLE_HOD,ROLE_PRINCIPAL,ROLE_ADMIN,ROLE_MANAGEMENT);
                var sub=subjects.findByInstitutionId(inst).stream().filter(s->subjectScope(a,s)).toList();var ids=sub.stream().map(Subject::getId).toList();
                var outcomes=db.list(Outcome.class,inst).stream().filter(o->ids.contains(o.subjectId)).toList();var evidence=db.list(Evidence.class,inst);
                boolean details=auth.is(a,ROLE_FACULTY,ROLE_HOD,ROLE_ADMIN);
                yield row("subjects",sub.stream().map(s->row("id",s.getId(),"code",s.getCode(),"name",s.getName())).toList(),
                    "outcomes",outcomes.stream().map(o->{var ev=evidence.stream().filter(e->e.outcomeId.equals(o.id)).toList();BigDecimal earned=ev.stream().map(e->e.earned).reduce(BigDecimal.ZERO,BigDecimal::add),possible=ev.stream().map(e->e.possible).reduce(BigDecimal.ZERO,BigDecimal::add);BigDecimal attainment=possible.signum()==0?null:earned.multiply(BigDecimal.valueOf(100)).divide(possible,2,RoundingMode.HALF_UP);return row("id",o.id,"subject",sub.stream().filter(s->s.getId().equals(o.subjectId)).findFirst().map(Subject::getCode).orElse("Subject"),"code",o.code,"programOutcome",o.programOutcome,"description",o.description,"threshold",o.threshold,"attainment",attainment,"evidenceCount",ev.size(),"met",attainment!=null&&attainment.compareTo(o.threshold)>=0);}).toList(),
                    "students",details?auth.students.findByInstitutionId(inst).stream().filter(s->auth.is(a,ROLE_ADMIN)||Objects.equals(s.getDepartment(),a.getDepartment())&&(!auth.is(a,ROLE_FACULTY)||Objects.equals(s.getSection(),a.getSection())&&Objects.equals(s.getCurrentSemester(),a.getSemester()))).map(s->row("id",s.getId(),"roll",s.getRollNo(),"name",s.getFirstName()+" "+s.getLastName())).toList():List.of());
            }
            case "insights" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_FACULTY,ROLE_COORDINATOR,ROLE_HOD,ROLE_PRINCIPAL,ROLE_MANAGEMENT);
                var list=auth.students.findByInstitutionId(inst).stream().filter(s->switch(a.getRole()){case ROLE_STUDENT->s.getUser().getId().equals(a.getId());case ROLE_FACULTY,ROLE_COORDINATOR->Objects.equals(s.getDepartment(),a.getDepartment())&&Objects.equals(s.getSection(),a.getSection())&&Objects.equals(s.getCurrentSemester(),a.getSemester());case ROLE_HOD->Objects.equals(s.getDepartment(),a.getDepartment());default->true;}).toList();
                var rows=list.stream().map(s->{var rec=attendance.findByStudentOrderBySessionDateDescPeriodNumberAsc(s);double pct=rec.isEmpty()?-1:100.0*rec.stream().filter(r->r.getStatus()==AttendanceStatus.PRESENT).count()/rec.size();var results=exams.findByStudentAndIsPublishedTrueOrderBySemesterDesc(s);long failed=results.stream().filter(r->"F".equals(r.getGrade())).count();String advice=pct<0?"Attendance data unavailable":pct<75?"Discuss attendance shortage and recovery plan":pct<80?"Monitor attendance trend":"Maintain attendance";if(failed>0)advice+="; review failed subjects and schedule support";return row("student",s.getRollNo(),"department",s.getDepartment(),"attendance",pct<0?null:Math.round(pct*10.0)/10.0,"cgpa",s.getCgpa(),"failedResults",failed,"advisory",advice,"needsSupport",pct>=0&&pct<75||failed>0);}).toList();
                boolean leadership=auth.is(a,ROLE_PRINCIPAL,ROLE_MANAGEMENT);yield row("metrics",row("students",rows.size(),"needsSupport",rows.stream().filter(r->Boolean.TRUE.equals(r.get("needsSupport"))).count()),"students",leadership?List.of():rows,"departments",leadership?list.stream().map(StudentProfile::getDepartment).distinct().map(dep->row("department",dep,"students",rows.stream().filter(r->dep.equals(r.get("department"))).count(),"needsSupport",rows.stream().filter(r->dep.equals(r.get("department"))&&Boolean.TRUE.equals(r.get("needsSupport"))).count())).toList():List.of());
            }
            case "payroll" -> {
                auth.actor(username,ROLE_ADMIN,ROLE_PRINCIPAL);
                yield row("staff",auth.users.findByInstitutionId(inst).stream().filter(u->!Set.of(ROLE_STUDENT,ROLE_PARENT,ROLE_ALUMNI,ROLE_RECRUITER).contains(u.getRole())).map(u->row("id",u.getId(),"username",u.getUsername(),"role",u.getRole())).toList(),"entries",db.list(Payroll.class,inst).stream().map(p->row("id",p.id,"staff",auth.users.findById(p.staffId).map(User::getUsername).orElse("Staff"),"month",p.month,"gross",p.gross,"deductions",p.deductions,"net",p.gross.subtract(p.deductions),"status",p.status,"reference",p.reference)).toList());
            }
            default -> throw new ResourceNotFoundException("Unknown institutional module");
        };
    }
    @Transactional
    public Map<String,Object> action(String username,String module,String command,Map<String,Object>d){
        User a=auth.actor(username);String inst=a.getInstitutionId();db.lockInstitution(inst);
        String id=switch(module+"/"+command){
            case "project-progress/milestone","project-progress/update" -> {
                auth.actor(username,ROLE_STUDENT);Project p=project(a,txt(d,"projectId",80));check(p.getStudent().getUser().getId().equals(a.getId())&&p.getStatus()==ProjectStatus.IN_PROGRESS,"Only your active project may be updated");
                if(command.equals("milestone")){Milestone m=new Milestone();m.projectId=p.getId();m.title=txt(d,"title",150);m.description=txt(d,"description",4000);m.dueDate=date(d,"dueDate");check(!m.dueDate.isBefore(LocalDate.now()),"Due date in past");yield db.add(inst,m).id;}
                Update u=new Update();u.projectId=p.getId();u.authorId=a.getId();u.progress=integer(d,"progress",0,100);u.updateText=txt(d,"updateText",4000);yield db.add(inst,u).id;
            }
            case "project-progress/submit-milestone" -> {auth.actor(username,ROLE_STUDENT);Milestone m=db.byId(Milestone.class,inst,txt(d,"id",80),true);Project p=project(a,m.projectId);check(p.getStudent().getUser().getId().equals(a.getId())&&p.getStatus()==ProjectStatus.IN_PROGRESS&&Set.of("OPEN","RETURNED").contains(m.status),"Milestone cannot be submitted");m.evidence=txt(d,"evidence",2000);m.status="SUBMITTED";yield m.id;}
            case "project-progress/review-milestone" -> {auth.actor(username,ROLE_FACULTY);Milestone m=db.byId(Milestone.class,inst,txt(d,"id",80),true);project(a,m.projectId);check(m.status.equals("SUBMITTED"),"Not awaiting review");m.status=txt(d,"status",20);check(Set.of("APPROVED","RETURNED").contains(m.status),"Invalid decision");m.remarks=txt(d,"remarks",2000);yield m.id;}
            case "project-progress/showcase" -> {auth.actor(username,ROLE_ADMIN,ROLE_HOD);Project p=project(a,txt(d,"projectId",80));check(p.getStatus()==ProjectStatus.APPROVED,"Only approved projects may be showcased");check(db.list(Showcase.class,inst).stream().noneMatch(x->x.projectId.equals(p.getId())),"Already showcased");Showcase x=new Showcase();x.projectId=p.getId();x.category=txt(d,"category",80);yield db.add(inst,x).id;}
            case "master-data/promotion" -> {
                auth.actor(username,ROLE_ADMIN);StudentProfile s=auth.student(a,txt(d,"studentId",80));String yr=txt(d,"academicYear",30);check(flag(d,"confirm"),"Confirm after review of official university promotion decision");check(db.list(Promotion.class,inst).stream().noneMatch(p->p.studentId.equals(s.getId())&&p.academicYear.equals(yr)),"Promotion already recorded for academic year");
                Promotion p=new Promotion();p.studentId=s.getId();p.academicYear=yr;p.fromSemester=s.getCurrentSemester();p.fromYear=s.getCurrentYear();p.decision=txt(d,"decision",30);check(Set.of("PROMOTE","HOLD").contains(p.decision),"Invalid decision");p.reviewReference=txt(d,"reviewReference",150);
                if(p.decision.equals("PROMOTE")){check(s.getCurrentSemester()<8,"Final-year graduation requires official alumni confirmation");s.setCurrentSemester(s.getCurrentSemester()+1);s.setCurrentYear((s.getCurrentSemester()+1)/2);auth.students.save(s);}p.toSemester=s.getCurrentSemester();p.toYear=s.getCurrentYear();yield db.add(inst,p).id;
            }
            case "accreditation/outcome" -> {auth.actor(username,ROLE_FACULTY,ROLE_HOD,ROLE_ADMIN);Subject s=subjects.findById(txt(d,"subjectId",80)).filter(x->subjectScope(a,x)).orElseThrow(()->new ResourceNotFoundException("Subject not in scope"));Outcome o=new Outcome();o.subjectId=s.getId();o.code=txt(d,"code",30);o.programOutcome=txt(d,"programOutcome",100);o.description=txt(d,"description",2000);o.threshold=decimal(d,"threshold","0","100");check(db.list(Outcome.class,inst).stream().noneMatch(x->x.subjectId.equals(o.subjectId)&&x.code.equals(o.code)),"Outcome code already exists");yield db.add(inst,o).id;}
            case "accreditation/evidence" -> {auth.actor(username,ROLE_FACULTY,ROLE_HOD,ROLE_ADMIN);Outcome o=db.byId(Outcome.class,inst,txt(d,"outcomeId",80),false);Subject s=subjects.findById(o.subjectId).filter(x->subjectScope(a,x)).orElseThrow(()->new ResourceNotFoundException("Subject not in scope"));StudentProfile st=auth.student(a,txt(d,"studentId",80));check(s.getDepartment().equals(st.getDepartment())&&(!auth.is(a,ROLE_FACULTY)||Objects.equals(st.getSection(),a.getSection())&&Objects.equals(st.getCurrentSemester(),a.getSemester())),"Student not in scope");Evidence e=new Evidence();e.outcomeId=o.id;e.studentId=st.getId();e.assessmentRef=txt(d,"assessmentRef",150);e.earned=decimal(d,"earned","0","10000");e.possible=decimal(d,"possible","0.01","10000");check(e.earned.compareTo(e.possible)<=0,"Earned exceeds possible");check(db.list(Evidence.class,inst).stream().noneMatch(x->x.outcomeId.equals(e.outcomeId)&&x.studentId.equals(e.studentId)&&x.assessmentRef.equals(e.assessmentRef)),"Evidence already recorded");yield db.add(inst,e).id;}
            case "payroll/entry" -> {auth.actor(username,ROLE_ADMIN);User staff=auth.users.findById(txt(d,"staffId",80)).filter(u->u.getInstitutionId().equals(inst)&&!Set.of(ROLE_STUDENT,ROLE_PARENT,ROLE_ALUMNI,ROLE_RECRUITER).contains(u.getRole())).orElseThrow(()->new ResourceNotFoundException("Staff not found"));Payroll p=new Payroll();p.staffId=staff.getId();p.month=txt(d,"month",7);try{YearMonth.parse(p.month);}catch(DateTimeException ex){throw new BadRequestException("Use YYYY-MM");}p.gross=decimal(d,"gross","0","1000000");p.deductions=decimal(d,"deductions","0","1000000");check(p.deductions.compareTo(p.gross)<=0,"Deductions exceed gross");p.reference=txt(d,"reference",150);check(db.list(Payroll.class,inst).stream().noneMatch(x->x.staffId.equals(p.staffId)&&x.month.equals(p.month)),"Entry already exists");yield db.add(inst,p).id;}
            case "payroll/approve" -> {auth.actor(username,ROLE_PRINCIPAL);Payroll p=db.byId(Payroll.class,inst,txt(d,"id",80),true);check(p.status.equals("DRAFT"),"Already approved");p.status="APPROVED";yield p.id;}
            default -> throw new ResourceNotFoundException("Unknown institutional action");
        };db.flush();auth.audit(a,module.toUpperCase(Locale.ROOT)+"_"+command.toUpperCase(Locale.ROOT),id,"Institutional workflow");return row("id",id);
    }
}
