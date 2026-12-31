package com.campusconnect.campus;

import com.campusconnect.campus.LearningRecords.*;
import com.campusconnect.exception.*;
import com.campusconnect.model.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static com.campusconnect.campus.CampusSupport.*;
import static com.campusconnect.model.Role.*;

@Service @RequiredArgsConstructor
public class LearningService {
    private final CampusStore db;
    private final CampusSupport support;
    private boolean student(User a){return support.is(a,ROLE_STUDENT);}
    private boolean instructor(User a){return support.is(a,ROLE_FACULTY,ROLE_INSTRUCTOR);}
    private User actor(String username){return support.actor(username,ROLE_STUDENT,ROLE_FACULTY,ROLE_INSTRUCTOR);}
    private boolean visible(User a,Course c){return student(a)?c.published&&(c.department==null||c.department.equals(support.own(a).getDepartment())):a.getId().equals(c.instructorId);}
    private Course course(User a,String id,boolean lock){Course c=db.byId(Course.class,a.getInstitutionId(),id,lock);if(!visible(a,c))throw new ResourceNotFoundException("Course not found");return c;}
    private Course ownCourse(User a,String id){if(!instructor(a))throw new AccessDeniedException("Instructor required");return course(a,id,true);}
    private boolean enrolled(User a,Course c){return db.list(Enrollment.class,a.getInstitutionId()).stream().anyMatch(e->e.courseId.equals(c.id)&&e.studentId.equals(support.own(a).getId()));}
    private Assessment assessment(User a,String id){Assessment x=db.byId(Assessment.class,a.getInstitutionId(),id,false);Course c=course(a,x.courseId,false);if(student(a)&&(!x.published||!enrolled(a,c)))throw new ResourceNotFoundException("Assessment unavailable");return x;}
    @Transactional(readOnly=true)
    public Map<String,Object> overview(String username){
        User a=actor(username);String inst=a.getInstitutionId();String sid=student(a)?support.own(a).getId():null;
        var courses=db.list(Course.class,inst).stream().filter(c->visible(a,c)).toList();
        var ids=courses.stream().map(c->c.id).toList();var enrollment=db.list(Enrollment.class,inst).stream().filter(e->ids.contains(e.courseId)&&(sid==null||sid.equals(e.studentId))).toList();
        Set<String> access=new HashSet<>();if(sid==null)access.addAll(ids);else enrollment.forEach(e->access.add(e.courseId));
        var lessons=db.list(Lesson.class,inst).stream().filter(l->access.contains(l.courseId)).sorted(Comparator.comparingInt(l->l.position)).toList();
        var completions=db.list(Completion.class,inst).stream().filter(c->access.contains(c.courseId)&&(sid==null||sid.equals(c.studentId))).toList();
        var assessments=db.list(Assessment.class,inst).stream().filter(x->access.contains(x.courseId)&&(sid==null||x.published)).toList();var assessmentIds=assessments.stream().map(x->x.id).toList();
        var attempts=db.list(Attempt.class,inst).stream().filter(x->assessmentIds.contains(x.assessmentId)&&(sid==null||sid.equals(x.studentId))).toList();
        return row("courses",courses.stream().map(c->row("id",c.id,"title",c.title,"department",c.department,"description",c.description,"published",c.published,"enrolled",enrollment.stream().anyMatch(e->e.courseId.equals(c.id)),"learners",enrollment.stream().filter(e->e.courseId.equals(c.id)).count(),"completedLessons",completions.stream().filter(e->e.courseId.equals(c.id)).count(),"lessons",lessons.stream().filter(l->l.courseId.equals(c.id)).count())).toList(),
            "lessons",lessons.stream().map(l->row("id",l.id,"courseId",l.courseId,"course",courses.stream().filter(c->c.id.equals(l.courseId)).findFirst().map(c->c.title).orElse("Course"),"title",l.title,"content",l.content,"resourceUrl",l.resourceUrl,"position",l.position,"completed",completions.stream().anyMatch(c->c.lessonId.equals(l.id)))).toList(),
            "assessments",assessments.stream().map(x->row("id",x.id,"title",x.title,"courseId",x.courseId,"durationMinutes",x.durationMinutes,"passPercentage",x.passPercentage,"published",x.published)).toList(),
            "results",attempts.stream().map(x->row("id",x.id,"assessmentId",x.assessmentId,"title",assessments.stream().filter(t->t.id.equals(x.assessmentId)).findFirst().map(t->t.title).orElse("Assessment"),"student",sid==null?support.name(a,x.studentId):"You","status",x.status,"score",x.score,"total",x.total,"flags",x.flags,"expiresAt",x.expiresAt,"submittedAt",x.submittedAt)).toList(),
            "questions",sid!=null?List.of():db.list(Question.class,inst).stream().filter(q->assessmentIds.contains(q.assessmentId)).map(q->row("id",q.id,"assessmentId",q.assessmentId,"prompt",q.prompt,"type",q.type,"marks",q.marks,"correctAnswer",q.correctAnswer,"optionA",q.optionA,"optionB",q.optionB,"optionC",q.optionC,"optionD",q.optionD)).toList(),
            "flags",sid!=null?List.of():db.list(Flag.class,inst).stream().filter(f->attempts.stream().anyMatch(t->t.id.equals(f.attemptId))).map(f->row("id",f.id,"attemptId",f.attemptId,"reason",f.reason,"time",f.createdAt)).toList());
    }
    @Transactional
    public Map<String,Object> action(String username,String command,Map<String,Object>d){
        User a=actor(username);String inst=a.getInstitutionId();db.lockInstitution(inst);
        String id=switch(command){
            case "course" -> {if(!instructor(a))throw new AccessDeniedException("Instructor required");Course c=new Course();c.title=txt(d,"title",150);c.description=txt(d,"description",4000);c.department=support.is(a,ROLE_FACULTY)?a.getDepartment():opt(d,"department",120);c.instructorId=a.getId();yield db.add(inst,c).id;}
            case "lesson" -> {Course c=ownCourse(a,txt(d,"courseId",80));Lesson l=new Lesson();l.courseId=c.id;l.title=txt(d,"title",150);l.content=txt(d,"content",12000);l.resourceUrl=https(d,"resourceUrl",false);l.position=integer(d,"position",1,10000);yield db.add(inst,l).id;}
            case "publish-course" -> {Course c=ownCourse(a,txt(d,"id",80));check(db.list(Lesson.class,inst).stream().anyMatch(l->l.courseId.equals(c.id)),"Add at least one lesson");c.published=true;yield c.id;}
            case "enroll" -> {support.actor(username,ROLE_STUDENT);Course c=course(a,txt(d,"id",80),true);check(!enrolled(a,c),"Already enrolled");Enrollment en=new Enrollment();en.studentId=support.own(a).getId();en.courseId=c.id;yield db.add(inst,en).id;}
            case "complete" -> {support.actor(username,ROLE_STUDENT);Lesson l=db.byId(Lesson.class,inst,txt(d,"id",80),false);Course c=course(a,l.courseId,false);check(enrolled(a,c),"Enroll first");String sid=support.own(a).getId();var prior=db.list(Completion.class,inst).stream().filter(q->q.lessonId.equals(l.id)&&q.studentId.equals(sid)).findFirst();if(prior.isPresent())yield prior.get().id;Completion x=new Completion();x.lessonId=l.id;x.studentId=sid;x.courseId=c.id;yield db.add(inst,x).id;}
            case "assessment" -> {Course c=ownCourse(a,txt(d,"courseId",80));Assessment x=new Assessment();x.courseId=c.id;x.title=txt(d,"title",150);x.durationMinutes=integer(d,"durationMinutes",1,180);x.passPercentage=integer(d,"passPercentage",0,100);x.maxFlags=integer(d,"maxFlags",1,100);yield db.add(inst,x).id;}
            case "question" -> {Assessment x=db.byId(Assessment.class,inst,txt(d,"assessmentId",80),true);ownCourse(a,x.courseId);check(!x.published,"Published assessments are immutable");Question q=new Question();q.assessmentId=x.id;q.type=txt(d,"type",20);q.prompt=txt(d,"prompt",4000);q.marks=integer(d,"marks",1,1000);q.correctAnswer=txt(d,"correctAnswer",1000);
                check(Set.of("MCQ","TRUE_FALSE","SHORT").contains(q.type),"Invalid question type");if(q.type.equals("MCQ")){q.optionA=txt(d,"optionA",1000);q.optionB=txt(d,"optionB",1000);q.optionC=txt(d,"optionC",1000);q.optionD=txt(d,"optionD",1000);check(Set.of("A","B","C","D").contains(q.correctAnswer),"Correct answer must be A, B, C or D");}
                if(q.type.equals("TRUE_FALSE"))check(Set.of("TRUE","FALSE").contains(q.correctAnswer),"Correct answer must be TRUE or FALSE");yield db.add(inst,q).id;}
            case "publish-assessment" -> {Assessment x=db.byId(Assessment.class,inst,txt(d,"id",80),true);ownCourse(a,x.courseId);check(db.list(Question.class,inst).stream().anyMatch(q->q.assessmentId.equals(x.id)),"Add questions first");x.published=true;yield x.id;}
            default -> throw new ResourceNotFoundException("Unknown learning action");
        };db.flush();support.audit(a,"LEARNING_"+command.toUpperCase(Locale.ROOT),id,"Learning workflow");return row("id",id);
    }
    private List<Question> questions(String inst,String assessmentId){return db.list(Question.class,inst).stream().filter(q->q.assessmentId.equals(assessmentId)).toList();}
    private Attempt ownAttempt(User a,String id){Attempt t=db.byId(Attempt.class,a.getInstitutionId(),id,true);if(!support.own(a).getId().equals(t.studentId))throw new ResourceNotFoundException("Attempt not found");return t;}
    private void finish(User a,Attempt t){
        if(!t.status.equals("IN_PROGRESS"))return;
        List<Question> questions=questions(a.getInstitutionId(),t.assessmentId);var answers=db.list(Answer.class,a.getInstitutionId()).stream().filter(x->x.attemptId.equals(t.id)).toList();
        int score=0,total=0;for(Question q:questions){total+=q.marks;var answer=answers.stream().filter(x->x.questionId.equals(q.id)).findFirst();if(answer.isPresent()){Answer x=answer.get();x.marks=q.correctAnswer.trim().equalsIgnoreCase(x.answer.trim())?q.marks:0;score+=x.marks;}}
        t.score=score;t.total=total;t.status="SUBMITTED";t.submittedAt=Instant.now();support.audit(a,"ASSESSMENT_SUBMITTED",t.id,"Score recorded");
    }
    private Map<String,Object> attemptView(User a,Attempt t,Assessment x){
        if(!Instant.now().isBefore(t.expiresAt))finish(a,t);
        var qs=new ArrayList<>(questions(a.getInstitutionId(),x.id));Collections.shuffle(qs,new Random(t.id.hashCode()));
        var answers=db.list(Answer.class,a.getInstitutionId()).stream().filter(y->y.attemptId.equals(t.id)).toList();
        return row("id",t.id,"title",x.title,"status",t.status,"expiresAt",t.expiresAt,"serverTime",Instant.now(),"flags",t.flags,"score",t.score,"total",t.total,"passed",t.status.equals("SUBMITTED")&&t.total>0&&100.0*t.score/t.total>=x.passPercentage,
            "questions",t.status.equals("IN_PROGRESS")?qs.stream().map(q->{var options=new ArrayList<Map<String,Object>>();if(q.type.equals("MCQ")){options.add(row("id","A","text",q.optionA));options.add(row("id","B","text",q.optionB));options.add(row("id","C","text",q.optionC));options.add(row("id","D","text",q.optionD));Collections.shuffle(options,new Random(Objects.hash(t.id,q.id)));}else if(q.type.equals("TRUE_FALSE")){options.add(row("id","TRUE","text","True"));options.add(row("id","FALSE","text","False"));}
            return row("id",q.id,"prompt",q.prompt,"type",q.type,"marks",q.marks,"options",options,"answer",answers.stream().filter(y->y.questionId.equals(q.id)).findFirst().map(y->y.answer).orElse(""));}).toList():List.of());
    }
    @Transactional
    public Map<String,Object> start(String username,String id){
        User a=support.actor(username,ROLE_STUDENT);String inst=a.getInstitutionId();db.lockInstitution(inst);Assessment x=assessment(a,id);String sid=support.own(a).getId();
        Attempt t=db.list(Attempt.class,inst).stream().filter(y->y.studentId.equals(sid)&&y.assessmentId.equals(x.id)).findFirst().orElseGet(()->{Attempt n=new Attempt();n.studentId=sid;n.assessmentId=x.id;n.expiresAt=Instant.now().plus(Duration.ofMinutes(x.durationMinutes));return db.add(inst,n);});
        return attemptView(a,t,x);
    }
    @Transactional
    public Map<String,Object> attempt(String username,String id,String action,Map<String,Object>d){
        User a=support.actor(username,ROLE_STUDENT);Attempt t=ownAttempt(a,id);Assessment x=assessment(a,t.assessmentId);
        if(!Instant.now().isBefore(t.expiresAt))finish(a,t);
        if(t.status.equals("IN_PROGRESS")){
            switch(action){
                case "save" -> {
                    String qid=txt(d,"questionId",80);Question q=db.byId(Question.class,a.getInstitutionId(),qid,false);check(q.assessmentId.equals(x.id),"Invalid question");String value=opt(d,"answer",2000);if(value==null)value="";
                    if(q.type.equals("MCQ"))check(value.isEmpty()||Set.of("A","B","C","D").contains(value),"Invalid answer");
                    if(q.type.equals("TRUE_FALSE"))check(value.isEmpty()||Set.of("TRUE","FALSE").contains(value),"Invalid answer");
                    var existing=db.list(Answer.class,a.getInstitutionId()).stream().filter(y->y.attemptId.equals(t.id)&&y.questionId.equals(qid)).findFirst();
                    Answer answer=existing.orElseGet(()->{Answer n=new Answer();n.attemptId=t.id;n.questionId=qid;return db.add(a.getInstitutionId(),n);});answer.answer=value;
                }
                case "flag" -> {Flag f=new Flag();f.attemptId=t.id;f.reason=txt(d,"reason",80);check(Set.of("TAB_HIDDEN","FOCUS_LOST","FULLSCREEN_EXIT").contains(f.reason),"Invalid flag");db.add(a.getInstitutionId(),f);t.flags++;if(t.flags>=x.maxFlags)finish(a,t);}
                case "submit" -> finish(a,t);
                case "resume" -> {}
                default -> throw new BadRequestException("Unknown attempt action");
            }
        }
        db.flush();return attemptView(a,t,x);
    }
}
