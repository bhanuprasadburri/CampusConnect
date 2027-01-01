package com.campusconnect;

import com.campusconnect.repository.StudentProfileRepository;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.razorpay.webhook-secret=local-webhook-test-secret","app.demo.student-password=Password@123","app.demo.parent-password=Parent@123","app.demo.staff-password=DemoStaff@123"})
@AutoConfigureMockMvc
class CampusExtensionTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired StudentProfileRepository students;
    private final Map<String,String> tokens=new HashMap<>();
    private String token(String user)throws Exception {
        if(tokens.containsKey(user))return tokens.get(user);
        String password=user.equals("22CS001")||user.equals("24CS042")?"Password@123":user.equals("parent@college.edu")?"Parent@123":"DemoStaff@123";
        String t="Bearer "+request("/api/v1/auth/login",null,Map.of("username",user,"password",password),200).path("token").asText();tokens.put(user,t);return t;
    }
    private JsonNode request(String url,String t,Map<String,?> body,int status)throws Exception{
        var req=post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));if(t!=null)req.header("Authorization",t);
        return json.readTree(mvc.perform(req).andExpect(status().is(status)).andReturn().getResponse().getContentAsString()).path("data");
    }
    private JsonNode act(String module,String command,String username,Map<String,?> body,int status)throws Exception{return request("/api/v1/campus/"+module+"/"+command,token(username),body,status);}
    private JsonNode getData(String module,String username,int status)throws Exception{return json.readTree(mvc.perform(get("/api/v1/campus/"+module).header("Authorization",token(username))).andExpect(status().is(status)).andReturn().getResponse().getContentAsString()).path("data");}
    private String sid(String roll){return students.findByRollNo(roll).orElseThrow().getId();}
    @Test void libraryLoanCapacityAndRoles()throws Exception {
        var d=Map.of("title","Testing library","isbn","TEST-LOAN","author","Test Author","category","Technology","copies",1);
        act("library","add-book","22CS001",d,403);
        String book=act("library","add-book","librarian",d,200).path("id").asText();
        String reservation=act("library","reserve","22CS001",Map.of("bookId",book),200).path("id").asText();
        act("library","reserve","22CS001",Map.of("bookId",book),400);
        act("library","issue","librarian",Map.of("bookId",book,"studentId",sid("22CS001")),200);
        act("library","issue","librarian",Map.of("bookId",book,"studentId",sid("24CS042")),400);
        assertEquals("ISSUED",getData("library","22CS001",200).path("loans").get(0).path("status").asText());
        assertEquals(0,getData("library","24CS042",200).path("loans").size());
        act("library","return","librarian",Map.of("id",reservation),200);
        act("library","return","librarian",Map.of("id",reservation),400);
    }
    @Test void hostelCapacityAndFeeLedger()throws Exception {
        String room=act("hostel","add-room","warden",Map.of("hostel","Test Hostel","room","T1","capacity",1,"fee",1500),200).path("id").asText();
        act("hostel","allocate","warden",Map.of("roomId",room,"studentId",sid("22CS001")),200);
        act("hostel","allocate","warden",Map.of("roomId",room,"studentId",sid("24CS042")),400);
        assertEquals(1,getData("hostel","22CS001",200).path("allocations").size());
        String id=act("hostel","request","22CS001",Map.of("category","OUT_PASS","reason","Test","fromDate",LocalDate.now().toString(),"toDate",LocalDate.now().plusDays(1).toString()),200).path("id").asText();
        act("hostel","resolve","warden",Map.of("id",id,"status","APPROVED","remarks","Verified"),200);
        assertEquals("APPROVED",getData("hostel","parent@college.edu",200).path("requests").get(0).path("status").asText());
    }
    @Test void transportLocationRestrictedToAllocatedStudent()throws Exception {
        String route=act("transport","add-route","transport",Map.of("name","Test Route","vehicle","TEST123","driver","Test","stops","A, B","fee",1000),200).path("id").asText();
        act("transport","allocate","transport",Map.of("routeId",route,"studentId",sid("22CS001"),"stop","A"),200);
        act("transport","location","transport",Map.of("id",route,"latitude",16.25,"longitude",80.25),200);
        assertEquals(16.25,getData("transport","22CS001",200).path("routes").get(0).path("latitude").asDouble());
        assertTrue(getData("transport","24CS042",200).path("routes").get(0).path("latitude").isNull());
        act("transport","location","22CS001",Map.of("id",route,"latitude",0,"longitude",0),403);
    }
    @Test void confidentialGrievanceNotVisibleToAdmin()throws Exception {
        String id=act("grievances","submit","22CS001",Map.of("category","ANTI_RAGGING","description","Private test report","confidential",true),200).path("id").asText();
        assertFalse(getData("grievances","admin",200).toString().contains(id));
        assertTrue(getData("grievances","principal",200).toString().contains(id));
        act("grievances","resolve","admin",Map.of("id",id,"status","CLOSED","response","Test"),403);
        act("grievances","resolve","principal",Map.of("id",id,"status","CLOSED","response","Reviewed"),200);
    }
    @Test void admissionMeritAndPrivateTracking()throws Exception {
        String intake=act("admissions","intake","admissions",Map.of("intake","Test 2030","department","CSE","program","B.Tech","seats",1,"minimumMerit",50),200).path("id").asText();
        var app=request("/api/v1/public/admissions/NEC/apply",null,Map.of("intakeId",intake,"name","Applicant Test","email","applicant-test@example.com","phone","0000000000","merit",84,"category","GENERAL","consent",true),200);
        String id=app.path("id").asText();String track=app.path("trackingToken").asText();assertFalse(track.isBlank());
        request("/api/v1/public/admissions/NEC/track",null,Map.of("id",id,"trackingToken","incorrect"),404);
        request("/api/v1/public/admissions/NEC/track",null,Map.of("id",id,"trackingToken",track),200);
        act("admissions","verify","admissions",Map.of("id",id,"merit",85,"remarks","Checked"),200);
        act("admissions","offer-next","admissions",Map.of("id",intake),400);
        act("admissions","close-intake","admissions",Map.of("id",intake),200);
        act("admissions","offer-next","admissions",Map.of("id",intake),200);
        act("admissions","offer-next","admissions",Map.of("id",intake),400);
        assertEquals("OFFERED",request("/api/v1/public/admissions/NEC/track",null,Map.of("id",id,"trackingToken",track),200).path("status").asText());
    }
    @Test void assessmentNoAnswerLeakAndOneAttempt()throws Exception {
        String course=act("learning","course","instructor",Map.of("title","Test course","description","Data structures"),200).path("id").asText();
        String lesson=act("learning","lesson","instructor",Map.of("courseId",course,"title","Test lesson","content","A test","position",1),200).path("id").asText();
        act("learning","publish-course","instructor",Map.of("id",course),200);
        act("learning","enroll","22CS001",Map.of("id",course),200);
        act("learning","complete","22CS001",Map.of("id",lesson),200);
        String assessment=act("learning","assessment","instructor",Map.of("courseId",course,"title","Quiz","durationMinutes",10,"passPercentage",50,"maxFlags",3),200).path("id").asText();
        String question=act("learning","question","instructor",Map.of("assessmentId",assessment,"type","MCQ","prompt","2+2","marks",10,"optionA","3","optionB","4","optionC","5","optionD","6","correctAnswer","B"),200).path("id").asText();
        act("learning","publish-assessment","instructor",Map.of("id",assessment),200);
        request("/api/v1/learning/assessment/"+assessment+"/start",token("24CS042"),Map.of(),404);
        var attempt=request("/api/v1/learning/assessment/"+assessment+"/start",token("22CS001"),Map.of(),200);
        assertFalse(attempt.toString().contains("correctAnswer"));String id=attempt.path("id").asText();
        request("/api/v1/learning/attempt/"+id+"/save",token("22CS001"),Map.of("questionId",question,"answer","B"),200);
        var finished=request("/api/v1/learning/attempt/"+id+"/submit",token("22CS001"),Map.of(),200);
        assertEquals(10,finished.path("score").asInt());assertTrue(finished.path("passed").asBoolean());
        assertEquals(id,request("/api/v1/learning/assessment/"+assessment+"/start",token("22CS001"),Map.of(),200).path("id").asText());
    }
    @Test void recruitApprovalAndConsent()throws Exception {
        String company=act("recruitment","company","recruiter",Map.of("name","Test Company","industry","IT","website","https://example.com","description","Testing"),200).path("id").asText();
        act("recruitment","approve-company","recruiter",Map.of("id",company),403);
        act("recruitment","approve-company","placement",Map.of("id",company),200);
        String job=act("recruitment","job","recruiter",Map.of("title","Developer","description","Test job","location","Remote","packageLpa","7","minCgpa",6,"branches","ALL","deadline",LocalDate.now().plusDays(30).toString()),200).path("id").asText();
        act("recruitment","approve-job","placement",Map.of("id",job),200);
        assertEquals("PUBLISHED",getData("recruitment","recruiter",200).path("jobs").get(0).path("status").asText());
    }
    @Test void systemAdminCannotAccessMarksOrFees()throws Exception {
        getData("system","system_admin",200);getData("finance","system_admin",403);getData("exam-office","system_admin",403);
        mvc.perform(get("/api/v1/staff/overview").header("Authorization",token("system_admin"))).andExpect(status().isForbidden());
    }
    @Test void simpleEventRequiresRegistrationCapacity()throws Exception {
        String event=act("events","create","principal",Map.of("title","Capacity workshop","category","WORKSHOP","venue","Hall","description","Test","startsAt",LocalDateTime.now().plusDays(2).toString(),"endsAt",LocalDateTime.now().plusDays(2).plusHours(1).toString(),"capacity",1),200).path("id").asText();
        act("events","register","22CS001",Map.of("id",event),200);act("events","register","24CS042",Map.of("id",event),400);
        act("events","cancel","22CS001",Map.of("id",event),200);act("events","register","24CS042",Map.of("id",event),200);
    }
    @Test void codingHiddenTestsNeverSentToStudents()throws Exception {
        String id=act("coding-challenges","problem","instructor",Map.of("title","Hidden test challenge","topic","Arrays","statement","Return the sum","difficulty","EASY"),200).path("id").asText();
        act("coding-challenges","publish","instructor",Map.of("id",id),400);
        act("coding-challenges","test-case","instructor",Map.of("id",id,"input","1 2","expected","3","sample",true),200);
        act("coding-challenges","test-case","instructor",Map.of("id",id,"input","private-test-input","expected","private-test-output","sample",false),200);
        act("coding-challenges","publish","instructor",Map.of("id",id),200);
        String view=getData("coding-challenges","22CS001",200).toString();
        assertTrue(view.contains("Hidden test challenge"));assertFalse(view.contains("private-test-input"));assertFalse(view.contains("private-test-output"));
        act("coding-challenges","test-case","instructor",Map.of("id",id,"input","3 4","expected","7","sample",true),400);
    }
    @Test void csvImportValidatesAndCreatesOnlyValidRows()throws Exception {
        String csv="rollNo,regNo,firstName,lastName,email,department,program,year,semester,section\nIMPORT001,IMPORTREG001,Test,Imported,import001@example.com,CSE,B.Tech,2,3,A\nINVALID002,IMPORTREG002,Test,Invalid,invalid-email,CSE,B.Tech,2,3,A";
        act("master-data","import-preview","22CS001",Map.of("csv",csv),403);
        var preview=act("master-data","import-preview","admin",Map.of("csv",csv),200);
        assertEquals(1,preview.path("valid").size());assertEquals(1,preview.path("errors").size());assertTrue(students.findByRollNo("IMPORT001").isEmpty());
        var created=act("master-data","import-commit","admin",Map.of("csv",csv),200);
        assertEquals(1,created.path("created").size());assertTrue(students.findByRollNo("IMPORT001").isPresent());
        assertFalse(created.path("created").get(0).path("temporaryPassword").asText().isBlank());
        assertEquals(0,act("master-data","import-commit","admin",Map.of("csv",csv),200).path("created").size());
    }
    @Test void accreditationOutcomeRequiresEvidenceAndComputesAttainment()throws Exception {
        var subjects=getData("accreditation","admin",200).path("subjects");String subject=subjects.get(0).path("id").asText();
        var scoped=students.findByRollNo("22CS001").orElseThrow();
        // Choose a subject from the student's own department via the exam-office catalogue.
        var catalogue=getData("exam-office","admin",200).path("subjects");
        for(var item:catalogue)if(item.path("department").asText().equals(scoped.getDepartment())){subject=item.path("id").asText();break;}
        String id=act("accreditation","outcome","admin",Map.of("subjectId",subject,"code","CO-TEST","programOutcome","PO1","description","Test","threshold",70),200).path("id").asText();
        act("accreditation","evidence","admin",Map.of("outcomeId",id,"studentId",sid("22CS001"),"assessmentRef","test-assessment","earned",8,"possible",10),200);
        act("accreditation","evidence","admin",Map.of("outcomeId",id,"studentId",sid("22CS001"),"assessmentRef","test-assessment","earned",8,"possible",10),400);
        for(var outcome:getData("accreditation","admin",200).path("outcomes"))if(outcome.path("id").asText().equals(id)){assertEquals(80.0,outcome.path("attainment").asDouble());assertTrue(outcome.path("met").asBoolean());return;}
        fail("Outcome not returned");
    }
}
