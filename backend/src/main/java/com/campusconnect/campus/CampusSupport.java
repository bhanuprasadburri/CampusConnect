package com.campusconnect.campus;

import com.campusconnect.exception.*;
import com.campusconnect.model.*;
import com.campusconnect.repository.*;
import com.campusconnect.service.AuthService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Component @RequiredArgsConstructor
public class CampusSupport {
    final AuthService auth;
    final StudentProfileRepository students;
    final UserRepository users;
    final FeeRecordRepository fees;
    final AuditEventRepository audits;
    final NotificationRepository notifications;
    public User actor(String username,Role... allowed){
        User a=auth.getAuthenticatedUser(username);
        if(allowed.length>0&&!is(a,allowed))throw new AccessDeniedException("Role not permitted");
        return a;
    }
    public boolean is(User a,Role... roles){return Arrays.asList(roles).contains(a.getRole());}
    public StudentProfile student(User a,String id){
        return students.findById(id).filter(s->a.getInstitutionId().equals(s.getInstitutionId())).orElseThrow(()->new ResourceNotFoundException("Student not found"));
    }
    public StudentProfile own(User a){
        if(!is(a,Role.ROLE_STUDENT))throw new AccessDeniedException("Student required");
        return students.findByUser(a).orElseThrow(()->new ResourceNotFoundException("Student profile not found"));
    }
    public Set<String> wards(User a){
        if(is(a,Role.ROLE_STUDENT))return Set.of(own(a).getId());
        if(!is(a,Role.ROLE_PARENT))throw new AccessDeniedException("Guardian required");
        return students.findByGuardianEmailIgnoreCaseAndInstitutionId(a.getEmail(),a.getInstitutionId()).stream().map(StudentProfile::getId).collect(Collectors.toSet());
    }
    public List<Map<String,Object>> roster(User a){
        return students.findByInstitutionId(a.getInstitutionId()).stream().map(s->row("id",s.getId(),"name",s.getFirstName()+" "+s.getLastName(),"roll",s.getRollNo(),"department",s.getDepartment())).toList();
    }
    public String name(User a,String id){return student(a,id).getRollNo();}
    public void audit(User a,String action,String id,String detail){
        audits.save(AuditEvent.builder().institutionId(a.getInstitutionId()).actor(a.getUsername()).action(action).entityId(id).detail(detail).build());
    }
    public void notify(User a,String studentId,String title,String message,String url){
        var s=student(a,studentId);
        notifyUser(s.getUser(),title,message,url);
        if(s.getGuardianEmail()!=null)users.findByEmail(s.getGuardianEmail()).filter(p->p.getRole()==Role.ROLE_PARENT&&p.getInstitutionId().equals(a.getInstitutionId())).ifPresent(p->notifyUser(p,title,message,url));
    }
    public void notifyUser(User user,String title,String message,String url){
        notifications.save(Notification.builder().user(user).title(title).message(message).category("CAMPUS").actionUrl(url).build());
    }
    public String charge(User a,String studentId,String category,BigDecimal amount,LocalDate due){
        if(amount==null||amount.signum()==0)return null;
        if(amount.signum()<0||amount.compareTo(new BigDecimal("1000000"))>0||amount.stripTrailingZeros().scale()>2)throw new BadRequestException("Invalid amount");
        return fees.save(FeeRecord.builder().student(student(a,studentId)).category(category).amount(amount).dueDate(due).build()).getId();
    }
    public static Map<String,Object> row(Object... pairs){
        Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],pairs[i+1]);return m;
    }
    public static void check(boolean condition,String message){if(!condition)throw new BadRequestException(message);}
    public static String txt(Map<String,Object> data,String key,int max){
        Object v=data.get(key);check(v instanceof String,"Enter "+key);String result=((String)v).trim();check(!result.isEmpty()&&result.length()<=max,"Invalid "+key);return result;
    }
    public static String opt(Map<String,Object> data,String key,int max){
        Object v=data.get(key);if(v==null||"".equals(v))return null;return txt(data,key,max);
    }
    public static int integer(Map<String,Object> data,String key,int min,int max){
        try{int v=new BigDecimal(String.valueOf(data.get(key))).intValueExact();check(v>=min&&v<=max,"Invalid "+key);return v;}
        catch(ArithmeticException|NumberFormatException ex){throw new BadRequestException("Invalid "+key);}
    }
    public static BigDecimal decimal(Map<String,Object> data,String key,String min,String max){
        try{BigDecimal v=new BigDecimal(String.valueOf(data.get(key)));check(v.compareTo(new BigDecimal(min))>=0&&v.compareTo(new BigDecimal(max))<=0&&v.stripTrailingZeros().scale()<=2,"Invalid "+key);return v;}
        catch(NumberFormatException ex){throw new BadRequestException("Invalid "+key);}
    }
    public static LocalDate date(Map<String,Object> data,String key){try{return LocalDate.parse(txt(data,key,10));}catch(java.time.DateTimeException e){throw new BadRequestException("Invalid "+key);}}
    public static LocalDateTime dateTime(Map<String,Object> data,String key){try{return LocalDateTime.parse(txt(data,key,32));}catch(java.time.DateTimeException e){throw new BadRequestException("Invalid "+key);}}
    public static boolean flag(Map<String,Object> data,String key){return Boolean.TRUE.equals(data.get(key))||"true".equals(data.get(key));}
    public static String https(Map<String,Object> data,String key,boolean required){
        String value=required?txt(data,key,600):opt(data,key,600);
        if(value==null)return null;
        try{var uri=java.net.URI.create(value);check("https".equals(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null,"Enter an HTTPS URL");}
        catch(IllegalArgumentException e){throw new BadRequestException("Invalid URL");}return value;
    }
}
