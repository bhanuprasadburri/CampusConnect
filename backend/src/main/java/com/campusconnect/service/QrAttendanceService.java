package com.campusconnect.service;

import com.campusconnect.model.*;
import com.campusconnect.repository.*;
import com.campusconnect.exception.BadRequestException;
import com.campusconnect.exception.ResourceNotFoundException;
import io.jsonwebtoken.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import javax.crypto.SecretKey;

@Service @RequiredArgsConstructor
public class QrAttendanceService {
    private final AuthService auth;
    private final UserRepository users;
    private final SubjectRepository subjects;
    private final AttendanceRecordRepository records;
    private final AuditEventRepository audit;
    private final SecretKey key=Jwts.SIG.HS256.key().build();

    @Transactional(readOnly=true)
    public Map<String,Object> issue(String username, String subjectId,int period) {
        User teacher=auth.getAuthenticatedUser(username);
        if(teacher.getRole()!=Role.ROLE_FACULTY)throw new AccessDeniedException("Faculty account required");
        if(period<1||period>12||teacher.getSection()==null||teacher.getSemester()==null||!subjectId.equals(teacher.getAssignedSubjectId()))throw new BadRequestException("Choose an assigned subject and period");
        Subject subject=subjects.findById(subjectId).filter(s->teacher.getInstitutionId().equals(s.getInstitutionId())&&Objects.equals(teacher.getDepartment(),s.getDepartment())&&Objects.equals(teacher.getSemester(),s.getSemester())).orElseThrow(()->new ResourceNotFoundException("Assigned subject not found"));
        Instant now=Instant.now(), expiry=now.plusSeconds(30);
        String token=Jwts.builder().subject(teacher.getId()).claim("kind","qr-attendance").claim("subjectId",subject.getId()).claim("date",LocalDate.now().toString()).claim("period",period).issuedAt(Date.from(now)).expiration(Date.from(expiry)).signWith(key).compact();
        return Map.of("token",token,"expiresAt",expiry,"subject",subject.getName());
    }
    @Transactional
    public boolean scan(String username,String token) {
        StudentProfile student=auth.getAuthenticatedStudent(username);
        Claims claims;try{claims=Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();}
        catch(JwtException|IllegalArgumentException e){throw new BadRequestException("QR token is invalid or expired");}
        if(!"qr-attendance".equals(claims.get("kind",String.class)))throw new BadRequestException("Invalid attendance token");
        User teacher=users.findById(claims.getSubject()).filter(u->u.getRole()==Role.ROLE_FACULTY&&"ACTIVE".equals(u.getStatus())).orElseThrow(()->new BadRequestException("Attendance session is no longer valid"));
        String subjectId=claims.get("subjectId",String.class);
        Subject subject=subjects.findById(subjectId).filter(s->s.getInstitutionId().equals(student.getInstitutionId())).orElseThrow(()->new BadRequestException("Invalid attendance subject"));
        if(!teacher.getInstitutionId().equals(student.getInstitutionId())||!Objects.equals(teacher.getDepartment(),student.getDepartment())||!Objects.equals(teacher.getSection(),student.getSection())||!Objects.equals(teacher.getSemester(),student.getCurrentSemester())||!Objects.equals(teacher.getAssignedSubjectId(),subjectId)||!Objects.equals(subject.getDepartment(),student.getDepartment())||!Objects.equals(subject.getSemester(),student.getCurrentSemester()))throw new AccessDeniedException("This session is not assigned to your class");
        LocalDate date=LocalDate.parse(claims.get("date",String.class));Integer period=claims.get("period",Integer.class);
        if(!LocalDate.now().equals(date)||period==null||period<1||period>12)throw new BadRequestException("Attendance session expired");
        if(records.findByStudentAndSubjectAndSessionDateAndPeriodNumber(student,subject,date,period).isPresent())return false;
        var r=records.saveAndFlush(AttendanceRecord.builder().student(student).subject(subject).sessionDate(date).periodNumber(period).status(AttendanceStatus.PRESENT).remarks("QR attendance").build());
        audit.save(AuditEvent.builder().institutionId(student.getInstitutionId()).actor(username).action("QR_ATTENDANCE").entityId(r.getId()).detail(subject.getCode()).build());
        return true;
    }
}
