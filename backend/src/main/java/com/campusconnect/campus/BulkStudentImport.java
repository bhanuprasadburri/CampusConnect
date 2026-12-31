package com.campusconnect.campus;

import com.campusconnect.model.*;
import com.campusconnect.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.campusconnect.campus.CampusSupport.*;
import static com.campusconnect.model.Role.*;

@Service @RequiredArgsConstructor
public class BulkStudentImport {
    private final CampusStore db;
    private final CampusSupport auth;
    private final PasswordEncoder passwords;
    /** Intentionally simple CSV dialect: no embedded newlines, commas or quoted fields; explicit headers and row errors. */
    @Transactional
    public Map<String,Object> run(String username,Map<String,Object> data,boolean commit){
        User a=auth.actor(username,ROLE_ADMIN);if(commit)db.lockInstitution(a.getInstitutionId());
        String csv=txt(data,"csv",100000);String[] lines=csv.split("\\R");check(lines.length>=2&&lines.length<=501,"Provide 1–500 student rows");check(lines[0].trim().equals("rollNo,regNo,firstName,lastName,email,department,program,year,semester,section"),"Unexpected CSV header");
        Set<String> rolls=new HashSet<>(),regs=new HashSet<>(),emails=new HashSet<>();for(var s:auth.students.findByInstitutionId(a.getInstitutionId()))regs.add(s.getRegNo());
        List<Map<String,Object>> valid=new ArrayList<>(),errors=new ArrayList<>(),created=new ArrayList<>();
        for(int i=1;i<lines.length;i++){
            if(lines[i].isBlank())continue;String[] x=lines[i].split(",",-1);for(int n=0;n<x.length;n++)x[n]=x[n].trim();
            try{
                check(x.length==10,"Expected 10 comma-separated fields");for(String field:x)check(!field.isBlank()&&field.length()<=120&&!field.contains("\""),"Missing, quoted or too-long field");
                int year=Integer.parseInt(x[7]),sem=Integer.parseInt(x[8]);check(year>=1&&year<=6&&sem>=1&&sem<=12&&(sem+1)/2==year,"Year and semester inconsistent");
                check(x[4].matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"),"Invalid email");
                check(!rolls.contains(x[0])&&!regs.contains(x[1])&&!auth.students.existsByRegNo(x[1])&&!emails.contains(x[4].toLowerCase(Locale.ROOT))&&auth.users.findByUsernameOrEmail(x[0],x[0]).isEmpty()&&auth.users.findByUsernameOrEmail(x[4],x[4]).isEmpty(),"Duplicate roll, registration or email");
                rolls.add(x[0]);regs.add(x[1]);emails.add(x[4].toLowerCase(Locale.ROOT));
                valid.add(row("row",i+1,"roll",x[0],"email",x[4],"department",x[5]));
                if(commit){String password=UUID.randomUUID().toString();User u=auth.users.save(User.builder().institutionId(a.getInstitutionId()).username(x[0]).email(x[4].toLowerCase(Locale.ROOT)).passwordHash(passwords.encode(password)).role(ROLE_STUDENT).department(x[5]).section(x[9]).semester(sem).build());StudentProfile s=auth.students.save(StudentProfile.builder().institutionId(a.getInstitutionId()).user(u).rollNo(x[0]).regNo(x[1]).firstName(x[2]).lastName(x[3]).department(x[5]).program(x[6]).currentYear(year).currentSemester(sem).section(x[9]).build());created.add(row("roll",x[0],"temporaryPassword",password,"studentId",s.getId()));auth.audit(a,"STUDENT_IMPORTED",s.getId(),"CSV row "+(i+1));}
            }catch(BadRequestException|NumberFormatException ex){errors.add(row("row",i+1,"message",ex instanceof BadRequestException?ex.getMessage():"Invalid year or semester"));}
        }
        return row("valid",valid,"errors",errors,"created",created,"committed",commit);
    }
}
