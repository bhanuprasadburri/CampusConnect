package com.campusconnect;

import com.campusconnect.repository.StudentProfileRepository;
import com.campusconnect.repository.SubjectRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import java.time.LocalDate;
import java.util.Map;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.razorpay.webhook-secret=local-webhook-test-secret","app.demo.student-password=Password@123","app.demo.parent-password=Parent@123","app.demo.staff-password=DemoStaff@123"}) @AutoConfigureMockMvc
class StaffWorkflowTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired StudentProfileRepository students;
    @Autowired SubjectRepository subjects;
    @Autowired com.campusconnect.repository.UserRepository users;
    @Autowired com.campusconnect.repository.FeeRecordRepository fees;
    @Autowired com.campusconnect.repository.ProjectRepository projects;

    private String token(String username,String password)throws Exception {
        var response=mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("username",username,"password",password))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer "+json.readTree(response).path("data").path("token").asText();
    }
    @Test void staffRoleAndScope()throws Exception {
        String staff=token("faculty","DemoStaff@123");
        String student=token("22CS001","Password@123");
        mvc.perform(get("/api/v1/staff/overview").header("Authorization",student)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/staff/overview").header("Authorization",staff)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.students.length()").value(1))
            .andExpect(jsonPath("$.data.subjects.length()").value(1));
        mvc.perform(get("/api/v1/student/dashboard").header("Authorization",staff)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/auth/session").header("Authorization",staff)).andExpect(status().isOk()).andExpect(jsonPath("$.data.role").value("ROLE_FACULTY"));
    }
    @Test void attendanceFlowsToStudentAndParent()throws Exception {
        var ward=students.findByRollNo("22CS001").orElseThrow();
        var other=students.findByRollNo("24CS042").orElseThrow();
        var subject=subjects.findByInstitutionIdAndDepartmentAndSemester(ward.getInstitutionId(),ward.getDepartment(),5).stream().filter(s->s.getCode().equals("CS501")).findFirst().orElseThrow();
        String staff=token("faculty","DemoStaff@123");
        var data=Map.of("studentId",ward.getId(),"subjectId",subject.getId(),"date",LocalDate.now().toString(),"period",12,"status","PRESENT");
        mvc.perform(post("/api/v1/staff/attendance").header("Authorization",staff).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data))).andExpect(status().isOk());
        var excluded=Map.of("studentId",other.getId(),"subjectId",subject.getId(),"date",LocalDate.now().toString(),"period",12,"status","PRESENT");
        mvc.perform(post("/api/v1/staff/attendance").header("Authorization",staff).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(excluded))).andExpect(status().isNotFound());
        String parent=token("parent@college.edu","Parent@123");
        mvc.perform(get("/api/v1/parent/wards/"+ward.getId()+"/overview").header("Authorization",parent)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.attendanceHistory[?(@.periodNumber == 12)].status").value(org.hamcrest.Matchers.hasItem("PRESENT")));
        String student=token("22CS001","Password@123");
        mvc.perform(get("/api/v1/student/attendance/history").header("Authorization",student)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.periodNumber == 12)].status").value(org.hamcrest.Matchers.hasItem("PRESENT")));
    }
    @Test void guardianLinksCannotBeEditedByStudent()throws Exception {
        String student=token("22CS001","Password@123");
        mvc.perform(put("/api/v1/student/profile").header("Authorization",student)
            .contentType(MediaType.APPLICATION_JSON).content("{\"guardianEmail\":\"other@college.edu\"}")).andExpect(status().isBadRequest());
    }
    @Test void noticesAreVisibleToStudent()throws Exception {
        String principal=token("principal","DemoStaff@123");
        mvc.perform(post("/api/v1/staff/notices").header("Authorization",principal).contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"Staff workflow test\",\"content\":\"Notice integration\",\"category\":\"GENERAL\",\"priority\":\"NORMAL\"}")).andExpect(status().isOk());
        String student=token("22CS001","Password@123");
        mvc.perform(get("/api/v1/student/notices").header("Authorization",student)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.title == 'Staff workflow test')].content").value(org.hamcrest.Matchers.hasItem("Notice integration")));
    }
    @Test void parentRequestPersistsAndFakePaymentRejected()throws Exception {
        var ward=students.findByRollNo("22CS001").orElseThrow();
        String parent=token("parent@college.edu","Parent@123");
        mvc.perform(post("/api/v1/parent/wards/"+ward.getId()+"/requests").header("Authorization",parent).contentType(MediaType.APPLICATION_JSON)
            .content("{\"requestType\":\"MENTOR_MEETING\",\"department\":\"Academic Affairs\",\"description\":\"Request from test guardian\"}")).andExpect(status().isOk());
        String student=token("22CS001","Password@123");
        mvc.perform(get("/api/v1/student/services/requests").header("Authorization",student))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data[?(@.requestType == 'MENTOR_MEETING')]").isNotEmpty());
        mvc.perform(post("/api/v1/payments/webhook").header("X-Razorpay-Signature","deadbeef").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isForbidden());
    }
    @Test void projectReviewRequiresEachRoleInOrder()throws Exception {
        String student=token("22CS001","Password@123");
        var guide=users.findByUsername("faculty").orElseThrow();
        var result=mvc.perform(post("/api/v1/student/projects").header("Authorization",student).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("title","Workflow test project","domain","Web","description","A test proposal","teamMembers","22CS001","guideUserId",guide.getId()))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String id=json.readTree(result).path("data").path("id").asText();
        var decision="{\"status\":\"APPROVE\",\"remarks\":\"Validated\"}";
        String hod=token("hod","DemoStaff@123"),faculty=token("faculty","DemoStaff@123"),coordinator=token("coordinator","DemoStaff@123");
        mvc.perform(patch("/api/v1/staff/projects/"+id).header("Authorization",hod).contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/staff/projects/"+id).header("Authorization",faculty).contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/staff/projects/"+id).header("Authorization",coordinator).contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/staff/projects/"+id).header("Authorization",hod).contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isOk());
        mvc.perform(put("/api/v1/student/projects/"+id).header("Authorization",student).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"APPROVED\"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/student/projects/"+id).header("Authorization",student).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SUBMITTED\"}")).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/staff/projects/"+id).header("Authorization",hod).contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/student/projects").header("Authorization",student)).andExpect(status().isOk()).andExpect(jsonPath("$.data[?(@.id == '"+id+"')].status").value(org.hamcrest.Matchers.hasItem("APPROVED")));
    }
    @Test void verifiedWebhookIsIdempotent()throws Exception {
        var ward=students.findByRollNo("22CS001").orElseThrow();
        var fee=fees.findByStudentOrderByDueDateAsc(ward).stream().filter(f->!"PAID".equals(f.getStatus())).findFirst().orElseThrow();
        fee.setProviderLinkId("plink_test_local");fees.save(fee);
        long amount=fee.getAmount().movePointRight(2).longValueExact();
        byte[] body=json.writeValueAsBytes(Map.of("event","payment_link.paid","payload",Map.of("payment_link",Map.of("entity",Map.of("reference_id",fee.getId(),"id","plink_test_local","status","paid","currency","INR","amount",amount,"amount_paid",amount,"order_id","order_test_local")))));
        javax.crypto.Mac mac=javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec("local-webhook-test-secret".getBytes(java.nio.charset.StandardCharsets.UTF_8),"HmacSHA256"));
        String signature=java.util.HexFormat.of().formatHex(mac.doFinal(body));
        for(int i=0;i<2;i++)mvc.perform(post("/api/v1/payments/webhook").header("X-Razorpay-Signature",signature).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals("PAID",fees.findById(fee.getId()).orElseThrow().getStatus());
        org.junit.jupiter.api.Assertions.assertEquals("CC-"+fee.getId(),fees.findById(fee.getId()).orElseThrow().getReceiptNo());
    }
    @Test void qrAttendanceIsScopedAndDuplicateSafe()throws Exception {
        var ward=students.findByRollNo("22CS001").orElseThrow();
        var subject=subjects.findByInstitutionIdAndDepartmentAndSemester(ward.getInstitutionId(),ward.getDepartment(),5).stream().filter(x->x.getCode().equals("CS501")).findFirst().orElseThrow();
        String faculty=token("faculty","DemoStaff@123"), student=token("22CS001","Password@123"), other=token("24CS042","Password@123");
        String response=mvc.perform(post("/api/v1/staff/attendance/qr").header("Authorization",faculty).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("subjectId",subject.getId(),"period",11))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String code=json.readTree(response).path("data").path("token").asText();
        String payload=json.writeValueAsString(Map.of("token",code));
        mvc.perform(post("/api/v1/student/attendance/qr").header("Authorization",other).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/student/attendance/qr").header("Authorization",student).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isOk()).andExpect(jsonPath("$.data.recorded").value(true));
        mvc.perform(post("/api/v1/student/attendance/qr").header("Authorization",student).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isOk()).andExpect(jsonPath("$.data.recorded").value(false));
    }
    @Test void marksNeedDifferentVerifier()throws Exception {
        var ward=students.findByRollNo("22CS001").orElseThrow();
        var subject=subjects.findByInstitutionIdAndDepartmentAndSemester(ward.getInstitutionId(),ward.getDepartment(),5).stream().filter(x->x.getCode().equals("CS501")).findFirst().orElseThrow();
        String admin=token("admin","DemoStaff@123"), exam=token("examination","DemoStaff@123");
        mvc.perform(post("/api/v1/staff/accounts").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"exam-verifier\",\"email\":\"exam-verifier@college.edu\",\"password\":\"DemoVerifier@123\",\"role\":\"ROLE_EXAMINATION\"}")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/staff/marks").header("Authorization",exam).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("studentId",ward.getId(),"subjectId",subject.getId(),"examSession","Verification test","internalMarks",20,"externalMarks",55)))).andExpect(status().isOk());
        String overview=mvc.perform(get("/api/v1/staff/overview").header("Authorization",exam)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String id=null;for(var m:json.readTree(overview).path("data").path("marks"))if("Verification test".equals(m.path("session").asText()))id=m.path("id").asText();
        org.junit.jupiter.api.Assertions.assertNotNull(id);
        mvc.perform(patch("/api/v1/staff/marks/"+id).header("Authorization",exam)).andExpect(status().isBadRequest());
        String verifier=token("exam-verifier","DemoVerifier@123");
        mvc.perform(patch("/api/v1/staff/marks/"+id).header("Authorization",verifier)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/student/academics/results").header("Authorization",token("22CS001","Password@123"))).andExpect(status().isOk());
    }
}
