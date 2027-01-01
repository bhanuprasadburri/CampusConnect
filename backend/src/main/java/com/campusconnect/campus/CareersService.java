package com.campusconnect.campus;

import com.campusconnect.campus.CampusRecords.*;
import com.campusconnect.exception.*;
import com.campusconnect.model.*;
import com.campusconnect.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static com.campusconnect.campus.CampusSupport.*;
import static com.campusconnect.model.Role.*;

@Service @RequiredArgsConstructor
public class CareersService {
    private final CampusStore db;
    private final CampusSupport auth;
    private final PlacementDriveRepository drives;
    private final PlacementApplicationRepository applications;
    @Transactional(readOnly=true)
    public Map<String,Object> overview(String username,String module){
        User a=auth.actor(username);String inst=a.getInstitutionId();
        if(module.equals("alumni")){
            auth.actor(username,ROLE_ALUMNI,ROLE_STUDENT,ROLE_ADMIN,ROLE_PRINCIPAL);
            var profiles=db.list(AlumniProfile.class,inst);boolean staff=auth.is(a,ROLE_ADMIN,ROLE_PRINCIPAL);
            var own=profiles.stream().filter(p->p.userId.equals(a.getId())).findFirst();
            String student=auth.is(a,ROLE_STUDENT)?auth.own(a).getId():null;
            return row("profiles",profiles.stream().filter(p->p.verified||staff||p.userId.equals(a.getId())).map(p->row("id",p.id,"name",p.name,"department",p.department,"graduationYear",p.graduationYear,"company",p.company,"role",p.role,"mentoring",p.mentoring,"verified",p.verified,"own",p.userId.equals(a.getId()))).toList(),
                "mentoring",db.list(Mentoring.class,inst).stream().filter(m->Objects.equals(student,m.studentId)||own.isPresent()&&own.get().id.equals(m.alumniId)).map(m->row("id",m.id,"alumni",profiles.stream().filter(p->p.id.equals(m.alumniId)).findFirst().map(p->p.name).orElse("Alumni"),"student",auth.name(a,m.studentId),"message",m.message,"status",m.status,"response",m.response)).toList(),
                "referrals",db.list(Referral.class,inst).stream().filter(r->r.published||staff||own.isPresent()&&own.get().id.equals(r.alumniId)).map(r->row("id",r.id,"title",r.title,"company",r.company,"url",r.url,"details",r.details,"published",r.published)).toList());
        }
        auth.actor(username,ROLE_RECRUITER,ROLE_PLACEMENT,ROLE_ADMIN,ROLE_STUDENT);
        boolean staff=auth.is(a,ROLE_PLACEMENT,ROLE_ADMIN),recruiter=auth.is(a,ROLE_RECRUITER);
        var companies=db.list(Company.class,inst).stream().filter(c->staff||recruiter&&c.ownerId.equals(a.getId())).toList();
        var companyIds=companies.stream().map(c->c.id).toList();
        var jobs=db.list(Job.class,inst).stream().filter(j->companyIds.contains(j.companyId)).toList();
        var student=auth.is(a,ROLE_STUDENT)?auth.own(a):null;
        Set<String> companyDriveIds=new HashSet<>();jobs.stream().filter(j->j.driveId!=null).forEach(j->companyDriveIds.add(j.driveId));
        var apps=applications.findByDriveInstitutionId(inst).stream().filter(p->student!=null?p.getStudent().getId().equals(student.getId()):companyDriveIds.contains(p.getDrive().getId())&&(!recruiter||Boolean.TRUE.equals(p.getRecruiterShareConsent()))).toList();
        return row("companies",companies.stream().map(c->row("id",c.id,"name",c.name,"industry",c.industry,"website",c.website,"status",c.status,"description",c.description)).toList(),
            "jobs",jobs.stream().map(j->row("id",j.id,"company",companies.stream().filter(c->c.id.equals(j.companyId)).findFirst().map(c->c.name).orElse("Company"),"title",j.title,"location",j.location,"packageLpa",j.packageLpa,"minCgpa",j.minCgpa,"branches",j.branches,"deadline",j.deadline,"status",j.status)).toList(),
            "applications",apps.stream().map(p->row("id",p.getId(),"student",student!=null?"You":p.getStudent().getFirstName()+" "+p.getStudent().getLastName(),"department",p.getStudent().getDepartment(),"cgpa",p.getStudent().getCgpa(),"company",p.getDrive().getCompanyName(),"title",p.getDrive().getJobRole(),"consent",Boolean.TRUE.equals(p.getRecruiterShareConsent()),"status",p.getStatus(),"remarks",p.getRemarks())).toList());
    }
    @Transactional
    public Map<String,Object> action(String username,String module,String action,Map<String,Object>d){
        User a=auth.actor(username);String inst=a.getInstitutionId();db.lockInstitution(inst);
        String id=switch(module+"/"+action){
            case "alumni/profile" -> {
                auth.actor(username,ROLE_ALUMNI);var existing=db.list(AlumniProfile.class,inst).stream().filter(p->p.userId.equals(a.getId())).findFirst();
                AlumniProfile p=existing.orElseGet(()->{AlumniProfile n=new AlumniProfile();n.userId=a.getId();return db.add(inst,n);});
                p.name=txt(d,"name",150);p.department=txt(d,"department",120);p.graduationYear=integer(d,"graduationYear",1900,Year.now().getValue());p.company=txt(d,"company",150);p.role=txt(d,"role",150);p.mentoring=flag(d,"mentoring");p.verified=false;yield p.id;
            }
            case "alumni/verify" -> {auth.actor(username,ROLE_ADMIN);AlumniProfile p=db.byId(AlumniProfile.class,inst,txt(d,"id",80),true);p.verified=true;yield p.id;}
            case "alumni/mentor" -> {
                auth.actor(username,ROLE_STUDENT);AlumniProfile p=db.byId(AlumniProfile.class,inst,txt(d,"id",80),true);check(p.verified&&p.mentoring,"Mentoring unavailable");String sid=auth.own(a).getId();check(db.list(Mentoring.class,inst).stream().noneMatch(m->m.alumniId.equals(p.id)&&m.studentId.equals(sid)&&m.status.equals("REQUESTED")),"Pending request already exists");Mentoring m=new Mentoring();m.alumniId=p.id;m.studentId=sid;m.message=txt(d,"message",2000);yield db.add(inst,m).id;
            }
            case "alumni/respond" -> {auth.actor(username,ROLE_ALUMNI);Mentoring m=db.byId(Mentoring.class,inst,txt(d,"id",80),true);AlumniProfile p=db.byId(AlumniProfile.class,inst,m.alumniId,false);if(!p.userId.equals(a.getId()))throw new org.springframework.security.access.AccessDeniedException("Not your request");check(m.status.equals("REQUESTED"),"Request already handled");String status=txt(d,"status",20);check(Set.of("ACCEPTED","DECLINED").contains(status),"Invalid status");m.status=status;m.response=txt(d,"response",2000);auth.notify(a,m.studentId,"Mentoring update",m.status,"/campus/alumni");yield m.id;}
            case "alumni/referral" -> {auth.actor(username,ROLE_ALUMNI);AlumniProfile p=db.list(AlumniProfile.class,inst).stream().filter(x->x.userId.equals(a.getId())&&x.verified).findFirst().orElseThrow(()->new BadRequestException("Verified alumni required"));Referral r=new Referral();r.alumniId=p.id;r.title=txt(d,"title",150);r.company=txt(d,"company",150);r.url=https(d,"url",true);r.details=txt(d,"details",2000);yield db.add(inst,r).id;}
            case "alumni/publish-referral" -> {auth.actor(username,ROLE_ADMIN);Referral r=db.byId(Referral.class,inst,txt(d,"id",80),true);r.published=true;yield r.id;}
            case "recruitment/company" -> {auth.actor(username,ROLE_RECRUITER);check(db.list(Company.class,inst).stream().noneMatch(x->x.ownerId.equals(a.getId())),"Company profile already submitted");Company c=new Company();c.ownerId=a.getId();c.name=txt(d,"name",150);c.industry=txt(d,"industry",100);c.website=https(d,"website",true);c.description=txt(d,"description",2000);yield db.add(inst,c).id;}
            case "recruitment/approve-company" -> {auth.actor(username,ROLE_PLACEMENT);Company c=db.byId(Company.class,inst,txt(d,"id",80),true);check(c.status.equals("PENDING"),"Already reviewed");c.status="APPROVED";yield c.id;}
            case "recruitment/job" -> {auth.actor(username,ROLE_RECRUITER);Company c=db.list(Company.class,inst).stream().filter(x->x.ownerId.equals(a.getId())&&x.status.equals("APPROVED")).findFirst().orElseThrow(()->new BadRequestException("Company approval required"));Job j=new Job();j.companyId=c.id;j.title=txt(d,"title",150);j.description=txt(d,"description",4000);j.location=txt(d,"location",150);j.packageLpa=txt(d,"packageLpa",100);j.branches=txt(d,"branches",255);j.minCgpa=decimal(d,"minCgpa","0","10");j.deadline=date(d,"deadline");check(!j.deadline.isBefore(LocalDate.now()),"Deadline in the past");yield db.add(inst,j).id;}
            case "recruitment/approve-job" -> {auth.actor(username,ROLE_PLACEMENT);Job j=db.byId(Job.class,inst,txt(d,"id",80),true);Company c=db.byId(Company.class,inst,j.companyId,false);check(j.status.equals("PENDING")&&c.status.equals("APPROVED")&&!j.deadline.isBefore(LocalDate.now()),"Job cannot be published");PlacementDrive drive=drives.save(PlacementDrive.builder().institutionId(inst).companyName(c.name).jobRole(j.title).description(j.description+"\nLocation: "+j.location).packageLpa(j.packageLpa).minCgpa(j.minCgpa).eligibleBranches(j.branches).deadline(j.deadline).build());j.driveId=drive.getId();j.status="PUBLISHED";yield j.id;}
            case "recruitment/consent" -> {auth.actor(username,ROLE_STUDENT);PlacementApplication p=applications.findById(txt(d,"id",80)).filter(x->x.getStudent().getId().equals(auth.own(a).getId())&&x.getDrive().getInstitutionId().equals(inst)).orElseThrow(()->new ResourceNotFoundException("Application not found"));p.setRecruiterShareConsent(flag(d,"consent"));applications.save(p);yield p.getId();}
            case "recruitment/review-application" -> {auth.actor(username,ROLE_RECRUITER);PlacementApplication p=applications.findById(txt(d,"id",80)).filter(x->x.getDrive().getInstitutionId().equals(inst)&&Boolean.TRUE.equals(x.getRecruiterShareConsent())).orElseThrow(()->new ResourceNotFoundException("Application not found"));var c=db.list(Company.class,inst).stream().filter(x->x.ownerId.equals(a.getId())&&x.status.equals("APPROVED")).findFirst().orElseThrow(()->new BadRequestException("Company not approved"));check(db.list(Job.class,inst).stream().anyMatch(j->j.companyId.equals(c.id)&&p.getDrive().getId().equals(j.driveId)),"Application not for your company");String next=txt(d,"status",40);var transitions=Map.of("APPLIED",List.of("SHORTLISTED","REJECTED"),"SHORTLISTED",List.of("INTERVIEW_SCHEDULED","REJECTED"),"INTERVIEW_SCHEDULED",List.of("OFFERED","REJECTED"));check(transitions.getOrDefault(p.getStatus(),List.of()).contains(next),"Invalid transition");p.setStatus(next);p.setRemarks(txt(d,"remarks",1000));applications.save(p);auth.notify(a,p.getStudent().getId(),"Placement update",p.getDrive().getCompanyName()+" · "+next,"/placements");yield p.getId();}
            default -> throw new ResourceNotFoundException("Unknown career action");
        };db.flush();auth.audit(a,module.toUpperCase(Locale.ROOT)+"_"+action.toUpperCase(Locale.ROOT),id,"Career workflow");return row("id",id);
    }
}
