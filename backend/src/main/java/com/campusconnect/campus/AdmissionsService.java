package com.campusconnect.campus;

import com.campusconnect.campus.CampusRecords.*;
import com.campusconnect.exception.*;
import com.campusconnect.model.*;
import com.campusconnect.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static com.campusconnect.campus.CampusSupport.*;
import static com.campusconnect.model.Role.*;

@Service @RequiredArgsConstructor
public class AdmissionsService {
    private final CampusStore db;
    private final CampusSupport auth;
    private final InstitutionRepository institutions;
    private final PasswordEncoder passwords;
    private final SecureRandom random=new SecureRandom();
    private String hash(String token){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    private Institution institution(String code){return institutions.findByCode(code).orElseThrow(()->new ResourceNotFoundException("College not found"));}
    private Map<String,Object> intakeRow(Intake x){return row("id",x.id,"intake",x.intake,"department",x.department,"program",x.program,"seats",x.seats,"minimumMerit",x.minimumMerit,"open",x.open);}
    @Transactional(readOnly=true)
    public Map<String,Object> available(String code){
        var i=institution(code);return row("institution",i.getName(),"intakes",db.list(Intake.class,i.getId()).stream().filter(x->x.open).map(this::intakeRow).toList());
    }
    @Transactional
    public Map<String,Object> apply(String code,Map<String,Object>d){
        var inst=institution(code);db.lockInstitution(inst.getId());Intake intake=db.byId(Intake.class,inst.getId(),txt(d,"intakeId",80),true);check(intake.open,"Applications closed");
        Admission a=new Admission();a.name=txt(d,"name",150);a.email=txt(d,"email",254).toLowerCase(Locale.ROOT);check(a.email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"),"Invalid email");a.phone=txt(d,"phone",30);a.intake=intake.intake;a.department=intake.department;a.program=intake.program;a.merit=decimal(d,"merit","0","100");a.category=txt(d,"category",80);a.documentReference=opt(d,"documentReference",600);check(flag(d,"consent"),"Consent to process admission data is required");
        check(db.list(Admission.class,inst.getId()).stream().noneMatch(x->x.email.equalsIgnoreCase(a.email)&&x.intake.equals(a.intake)),"Application already exists for this intake");
        byte[] bytes=new byte[32];random.nextBytes(bytes);String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);a.trackingHash=hash(token);db.add(inst.getId(),a);
        return row("id",a.id,"trackingToken",token,"status",a.status);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> track(String code,Map<String,Object>d){
        var inst=institution(code);Admission a=db.byId(Admission.class,inst.getId(),txt(d,"id",80),false);String hashed=hash(txt(d,"trackingToken",100));if(!MessageDigest.isEqual(hashed.getBytes(StandardCharsets.US_ASCII),a.trackingHash.getBytes(StandardCharsets.US_ASCII)))throw new ResourceNotFoundException("Application not found");
        return row("id",a.id,"department",a.department,"program",a.program,"intake",a.intake,"status",a.status,"remarks",a.remarks);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> overview(String username){
        User u=auth.actor(username,ROLE_ADMISSIONS,ROLE_ADMIN,ROLE_MANAGEMENT);boolean summary=auth.is(u,ROLE_MANAGEMENT);
        List<Admission> apps=db.list(Admission.class,u.getInstitutionId());
        return row("intakes",db.list(Intake.class,u.getInstitutionId()).stream().map(this::intakeRow).toList(),
            "metrics",row("applications",apps.size(),"verified",apps.stream().filter(a->a.status.equals("VERIFIED")).count(),"offered",apps.stream().filter(a->a.status.equals("OFFERED")).count(),"admitted",apps.stream().filter(a->a.status.equals("ADMITTED")).count()),
            "applications",summary?List.of():apps.stream().sorted(Comparator.comparing((Admission a)->a.merit).reversed().thenComparing(a->a.createdAt).thenComparing(a->a.id)).map(a->row("id",a.id,"name",a.name,"email",a.email,"phone",a.phone,"department",a.department,"intake",a.intake,"merit",a.merit,"category",a.category,"documentReference",a.documentReference,"status",a.status,"remarks",a.remarks)).toList());
    }
    @Transactional
    public Map<String,Object> action(String username,String command,Map<String,Object>d){
        User u=auth.actor(username,ROLE_ADMISSIONS,ROLE_ADMIN);String inst=u.getInstitutionId();db.lockInstitution(inst);String id;
        if(command.equals("intake")){
            Intake x=new Intake();x.intake=txt(d,"intake",100);x.department=txt(d,"department",120);x.program=txt(d,"program",100);x.seats=integer(d,"seats",1,5000);x.minimumMerit=decimal(d,"minimumMerit","0","100");
            check(db.list(Intake.class,inst).stream().noneMatch(i->i.intake.equals(x.intake)&&i.department.equals(x.department)),"Intake already exists");id=db.add(inst,x).id;
        }else if(command.equals("close-intake")){
            Intake x=db.byId(Intake.class,inst,txt(d,"id",80),true);x.open=false;id=x.id;
        }else if(command.equals("offer-next")){
            Intake x=db.byId(Intake.class,inst,txt(d,"id",80),true);check(!x.open,"Close applications before making a merit-based offer");var apps=db.list(Admission.class,inst).stream().filter(a->a.intake.equals(x.intake)&&a.department.equals(x.department)).toList();
            check(apps.stream().noneMatch(a->a.status.equals("SUBMITTED")),"Complete verification of submitted applications first");
            check(apps.stream().filter(a->Set.of("ADMITTED","OFFERED").contains(a.status)).count()<x.seats,"No seats available");
            Admission top=apps.stream().filter(a->a.status.equals("VERIFIED")&&a.merit.compareTo(x.minimumMerit)>=0).sorted(Comparator.comparing((Admission a)->a.merit).reversed().thenComparing(a->a.createdAt).thenComparing(a->a.id)).findFirst().orElseThrow(()->new BadRequestException("No eligible verified applications"));top.status="OFFERED";top.remarks="Seat offered; contact admissions office to complete verification and fee payment.";id=top.id;
        }else{
            Admission a=db.byId(Admission.class,inst,txt(d,"id",80),true);id=a.id;
            switch(command){
                case "verify" -> {check(a.status.equals("SUBMITTED"),"Application is not pending verification");a.merit=decimal(d,"merit","0","100");a.remarks=txt(d,"remarks",2000);a.status="VERIFIED";}
                case "reject" -> {check(Set.of("SUBMITTED","VERIFIED","OFFERED").contains(a.status),"Application cannot be rejected");a.remarks=txt(d,"remarks",2000);a.status="REJECTED";}
                case "matriculate" -> {
                    auth.actor(username,ROLE_ADMIN);check(a.status.equals("OFFERED"),"Seat offer required");check(flag(d,"verifiedPayment"),"Verify the official fee receipt before matriculation");String receipt=txt(d,"receiptReference",120);
                    String roll=txt(d,"rollNo",80),reg=txt(d,"regNo",80),email=txt(d,"collegeEmail",254).toLowerCase(Locale.ROOT),pw=txt(d,"password",72),section=txt(d,"section",50);
                    check(email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")&&pw.length()>=12,"Invalid college email or password (12+ characters)");
                    check(auth.users.findByUsernameOrEmail(roll,roll).isEmpty()&&auth.users.findByUsernameOrEmail(email,email).isEmpty()&&auth.students.findByRollNo(roll).isEmpty(),"Existing student account");
                    User student=auth.users.save(User.builder().username(roll).email(email).passwordHash(passwords.encode(pw)).institutionId(inst).role(ROLE_STUDENT).department(a.department).section(section).semester(1).build());
                    String[] names=a.name.split("\\s+",2);StudentProfile profile=auth.students.save(StudentProfile.builder().user(student).institutionId(inst).rollNo(roll).regNo(reg).firstName(names[0]).lastName(names.length>1?names[1]:"").department(a.department).program(a.program).currentYear(1).currentSemester(1).section(section).phone(a.phone).build());
                    a.studentId=profile.getId();a.status="ADMITTED";a.remarks="Admission confirmed by college administration.";auth.audit(u,"ADMISSION_RECEIPT_VERIFIED",id,receipt);
                }
                default -> throw new ResourceNotFoundException("Unknown admissions action");
            }
        }
        db.flush();auth.audit(u,"ADMISSIONS_"+command.toUpperCase(Locale.ROOT),id,"Admission workflow");return row("id",id);
    }
}
