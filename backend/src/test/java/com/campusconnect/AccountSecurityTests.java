package com.campusconnect;
import com.campusconnect.model.*;
import com.campusconnect.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import java.util.Map;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.razorpay.webhook-secret=local-webhook-test-secret","app.demo.student-password=Password@123","app.demo.parent-password=Parent@123","app.demo.staff-password=DemoStaff@123"})
@AutoConfigureMockMvc
class AccountSecurityTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    private void account(String name){var a=users.findByUsername("admin").orElseThrow();users.save(User.builder().username(name).email(name+"@example.com").institutionId(a.getInstitutionId()).passwordHash(encoder.encode("LocalTestOnly123")).role(Role.ROLE_PARENT).build());}
    private String login(String user,String pass,int status)throws Exception{
        return json.readTree(mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("username",user,"password",pass)))).andExpect(status().is(status)).andReturn().getResponse().getContentAsString()).path("data").path("token").asText();
    }
    @Test void logoutRevokesAllExistingTokens()throws Exception{
        account("session-test");String token=login("session-test","LocalTestOnly123",200);
        mvc.perform(post("/api/v1/auth/logout").header("Authorization","Bearer "+token)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/session").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
        login("session-test","LocalTestOnly123",200);
    }
    @Test void repeatedFailuresLockAccount()throws Exception{
        account("lock-test");
        for(int i=0;i<5;i++)login("lock-test","wrong-password",401);
        login("lock-test","LocalTestOnly123",401);
    }
    private String otp(String secret,long step)throws Exception{
        var bytes=new java.io.ByteArrayOutputStream();int buffer=0,bits=0;
        for(char c:secret.toCharArray()){buffer=(buffer<<5)|"ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c);bits+=5;if(bits>=8){bits-=8;bytes.write((buffer>>bits)&255);}}
        var mac=javax.crypto.Mac.getInstance("HmacSHA1");mac.init(new javax.crypto.spec.SecretKeySpec(bytes.toByteArray(),"HmacSHA1"));
        byte[] d=mac.doFinal(java.nio.ByteBuffer.allocate(8).putLong(step).array());int o=d[d.length-1]&15;
        int n=((d[o]&127)<<24)|((d[o+1]&255)<<16)|((d[o+2]&255)<<8)|(d[o+3]&255);return String.format(java.util.Locale.ROOT,"%06d",n%1000000);
    }
    @Test void authenticatorEnrollmentRevokesOldSessionAndRejectsReplay()throws Exception{
        account("totp-test");String previous=login("totp-test","LocalTestOnly123",200);
        var body=Map.of("username","totp-test","password","LocalTestOnly123");
        var response=mvc.perform(post("/api/v1/auth/mfa/setup").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String secret=json.readTree(response).path("data").path("secret").asText();long step=java.time.Instant.now().getEpochSecond()/30;
        var confirmation=Map.of("username","totp-test","password","LocalTestOnly123","otp",otp(secret,step));
        mvc.perform(post("/api/v1/auth/mfa/confirm").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(confirmation))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/session").header("Authorization","Bearer "+previous)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(confirmation))).andExpect(status().isUnauthorized());
        var next=Map.of("username","totp-test","password","LocalTestOnly123","otp",otp(secret,step+1));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(next))).andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(next))).andExpect(status().isUnauthorized());
    }
}
