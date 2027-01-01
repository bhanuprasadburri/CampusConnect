package com.campusconnect.campus;

import com.campusconnect.campus.CodingRecords.*;
import com.campusconnect.exception.*;
import com.campusconnect.model.*;
import com.campusconnect.service.CodeExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static com.campusconnect.campus.CampusSupport.*;
import static com.campusconnect.model.Role.*;

@Service @RequiredArgsConstructor
public class CodingService {
    private final CampusStore db;
    private final CampusSupport auth;
    private final CodeExecutionService judge;
    private final java.util.concurrent.ConcurrentHashMap<String,Long> recent=new java.util.concurrent.ConcurrentHashMap<>();
    @Transactional(readOnly=true)
    public Map<String,Object> overview(String username){
        User a=auth.actor(username,ROLE_STUDENT,ROLE_INSTRUCTOR,ROLE_FACULTY,ROLE_PLACEMENT);String inst=a.getInstitutionId();boolean student=auth.is(a,ROLE_STUDENT),report=auth.is(a,ROLE_PLACEMENT);String sid=student?auth.own(a).getId():null;
        var problems=db.list(Problem.class,inst).stream().filter(p->student?p.published&&(p.opensAt==null||!p.opensAt.isAfter(Instant.now())):report?p.published:p.authorId.equals(a.getId())).toList();
        Set<String> ids=new HashSet<>();problems.forEach(p->ids.add(p.id));
        var cases=db.list(TestCase.class,inst).stream().filter(t->ids.contains(t.problemId)&&(!student||t.sample)&&(!report)).toList();
        var subs=db.list(Submission.class,inst).stream().filter(s->ids.contains(s.problemId)&&(student?Objects.equals(s.studentId,sid):true)).toList();
        return row("judgeConfigured",!judge.getSupportedLanguages().isEmpty(),"languages",judge.getSupportedLanguages(),
            "problems",problems.stream().map(p->row("id",p.id,"title",p.title,"topic",p.topic,"difficulty",p.difficulty,"statement",p.statement,"hints",p.hints,"published",p.published,"opensAt",p.opensAt,"closesAt",p.closesAt,"solved",student&&subs.stream().anyMatch(s->s.problemId.equals(p.id)&&s.verdict.equals("ACCEPTED")))).toList(),
            "cases",cases.stream().map(t->row("id",t.id,"problemId",t.problemId,"input",t.input,"expected",t.expected,"sample",t.sample)).toList(),
            "submissions",subs.stream().map(s->row("id",s.id,"problem",problems.stream().filter(p->p.id.equals(s.problemId)).findFirst().map(p->p.title).orElse("Problem"),"student",student?"You":auth.name(a,s.studentId),"language",s.language,"verdict",s.verdict,"passed",s.passed,"total",s.total,"createdAt",s.createdAt,"source",student?s.source:null)).toList());
    }
    private static String raw(Map<String,Object>d,String key,int max){Object value=d.get(key);if(value==null)return "";check(value instanceof String&&((String)value).length()<=max,"Invalid "+key);return (String)value;}
    private Problem owned(User a,String id){Problem p=db.byId(Problem.class,a.getInstitutionId(),id,true);check(p.authorId.equals(a.getId()),"Problem not in your scope");return p;}
    @Transactional
    public Map<String,Object> action(String username,String command,Map<String,Object>d){
        User a=auth.actor(username,ROLE_STUDENT,ROLE_INSTRUCTOR,ROLE_FACULTY);String inst=a.getInstitutionId();
        if(command.equals("submit")){
            auth.actor(username,ROLE_STUDENT);Problem p=db.byId(Problem.class,inst,txt(d,"id",80),false);check(p.published&&(p.opensAt==null||!p.opensAt.isAfter(Instant.now()))&&(p.closesAt==null||p.closesAt.isAfter(Instant.now())),"Problem is not open");
            String language=txt(d,"language",20),source=raw(d,"source",20000);check(judge.getSupportedLanguages().contains(language),"Isolated judge is not configured or language unsupported");
            long now=System.currentTimeMillis();Long previous=recent.put(a.getId(),now);if(previous!=null&&now-previous<10000)throw new RateLimitException("Wait before submitting again");
            List<TestCase> cases=db.list(TestCase.class,inst).stream().filter(t->t.problemId.equals(p.id)).toList();check(!cases.isEmpty(),"No grading tests");Submission s=new Submission();s.studentId=auth.own(a).getId();s.problemId=p.id;s.language=language;s.source=source;s.total=cases.size();s.verdict="ACCEPTED";
            for(TestCase t:cases){String verdict=judge.judgeCase(language,source,t.input,t.expected);if(verdict.equals("ACCEPTED"))s.passed++;else{if(s.verdict.equals("ACCEPTED"))s.verdict=verdict;if(verdict.equals("JUDGE_UNAVAILABLE")){s.verdict=verdict;break;}}}
            db.add(inst,s);auth.audit(a,"CODING_SUBMITTED",s.id,s.verdict);return row("id",s.id,"verdict",s.verdict,"passed",s.passed,"total",s.total);
        }
        auth.actor(username,ROLE_INSTRUCTOR,ROLE_FACULTY);db.lockInstitution(inst);
        String id=switch(command){
            case "problem" -> {Problem p=new Problem();p.authorId=a.getId();p.title=txt(d,"title",150);p.statement=txt(d,"statement",12000);p.topic=txt(d,"topic",100);p.difficulty=txt(d,"difficulty",20);check(Set.of("EASY","MEDIUM","HARD").contains(p.difficulty),"Invalid difficulty");p.hints=opt(d,"hints",4000);if(d.get("opensAt")!=null)p.opensAt=dateTime(d,"opensAt").atZone(ZoneId.systemDefault()).toInstant();if(d.get("closesAt")!=null)p.closesAt=dateTime(d,"closesAt").atZone(ZoneId.systemDefault()).toInstant();check(p.opensAt==null||p.closesAt==null||p.closesAt.isAfter(p.opensAt),"Invalid contest window");yield db.add(inst,p).id;}
            case "test-case" -> {Problem p=owned(a,txt(d,"id",80));check(!p.published,"Published problem is immutable");check(db.list(TestCase.class,inst).stream().filter(t->t.problemId.equals(p.id)).count()<5,"Maximum five cases in this local judge adapter");TestCase t=new TestCase();t.problemId=p.id;t.sample=flag(d,"sample");t.input=raw(d,"input",10000);t.expected=raw(d,"expected",10000);yield db.add(inst,t).id;}
            case "publish" -> {Problem p=owned(a,txt(d,"id",80));check(db.list(TestCase.class,inst).stream().anyMatch(t->t.problemId.equals(p.id)&&!t.sample),"At least one hidden test is required");p.published=true;yield p.id;}
            default -> throw new ResourceNotFoundException("Unknown coding action");
        };auth.audit(a,"CODING_"+command.toUpperCase(Locale.ROOT),id,"Problem management");return row("id",id);
    }
}
