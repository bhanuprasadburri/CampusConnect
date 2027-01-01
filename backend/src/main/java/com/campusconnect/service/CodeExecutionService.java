package com.campusconnect.service;

import com.campusconnect.dto.CodeExecutionRequest;
import com.campusconnect.dto.CodeExecutionResponse;
import com.campusconnect.exception.BadRequestException;
import com.campusconnect.exception.RateLimitException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;

@Service
public class CodeExecutionService {
    // Standard Judge0 CE language IDs; point this at a compatible isolated instance.
    private static final Map<String,Integer> LANGUAGES=Map.of("C",50,"C++",54,"Java",62,"JavaScript",63,"Python",71);
    private final ObjectMapper mapper;
    private final String baseUrl;
    private final String authToken;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Semaphore slots=new Semaphore(4);
    private final Map<String,Long> lastRun=new ConcurrentHashMap<>();

    public CodeExecutionService(ObjectMapper mapper,@Value("${app.judge0.base-url:}") String baseUrl,@Value("${app.judge0.auth-token:}") String authToken) {
        this.mapper=mapper;this.baseUrl=baseUrl.replaceAll("/+$","");this.authToken=authToken;
    }
    public List<String> getSupportedLanguages(){return baseUrl.isBlank()?List.of():LANGUAGES.keySet().stream().sorted().toList();}
    public CodeExecutionResponse executeCode(String username,CodeExecutionRequest request) {
        if(baseUrl.isBlank())throw new BadRequestException("Coding judge is not configured. Ask your administrator to connect an isolated Judge0 service.");
        Integer language=LANGUAGES.get(request.getProgrammingLanguage());
        if(language==null)throw new BadRequestException("Unsupported programming language");
        String source=request.getSourceCode(), stdin=request.getStandardInput()==null?"":request.getStandardInput();
        if(source==null||source.isBlank()||source.length()>50000||stdin.length()>10000)throw new BadRequestException("Invalid source or input size");
        long now=System.currentTimeMillis();
        Long previous=lastRun.put(username,now);
        if(previous!=null&&now-previous<1500)throw new RateLimitException("Wait before running another program");
        if(!slots.tryAcquire())throw new RateLimitException("Coding judge is busy. Try again shortly.");
        try {
            String body=mapper.writeValueAsString(Map.of("source_code",source,"language_id",language,"stdin",stdin,"cpu_time_limit",2,"wall_time_limit",5,"memory_limit",128000,"enable_network",false));
            HttpRequest.Builder builder=HttpRequest.newBuilder(URI.create(baseUrl+"/submissions?base64_encoded=false&wait=true")).timeout(Duration.ofSeconds(20)).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body));
            if(!authToken.isBlank())builder.header("X-Auth-Token",authToken);
            var response=http.send(builder.build(),HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()!=200&&response.statusCode()!=201)throw new BadRequestException("Judge service unavailable (HTTP "+response.statusCode()+")");
            JsonNode result=mapper.readTree(response.body());
            int status=result.path("status").path("id").asInt();
            if(status<=2)throw new BadRequestException("Judge did not finish within the response window");
            String compile=field(result,"compile_output"), runtime=field(result,"stderr");
            if(status!=3&&status!=6&&runtime.isBlank())runtime=result.path("status").path("description").asText("Execution failed");
            return new CodeExecutionResponse(field(result,"stdout"),compile,runtime,field(result,"time")+" s",status!=6&&status!=13);
        } catch(BadRequestException e){throw e;}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new BadRequestException("Judge request interrupted");}
        catch(Exception e){throw new BadRequestException("Could not contact the configured coding judge");}
        finally {slots.release();}
    }
    public String judgeCase(String language,String source,String stdin,String expected){
        if(baseUrl.isBlank())throw new BadRequestException("Coding judge is not configured");
        Integer languageId=LANGUAGES.get(language);if(languageId==null)throw new BadRequestException("Unsupported programming language");
        if(source==null||source.isBlank()||source.length()>20000||stdin==null||stdin.length()>10000||expected==null||expected.length()>10000)throw new BadRequestException("Invalid submission");
        if(!slots.tryAcquire())throw new RateLimitException("Coding judge is busy");
        try{
            var payload=Map.of("source_code",source,"language_id",languageId,"stdin",stdin,"expected_output",expected,"cpu_time_limit",2,"wall_time_limit",5,"memory_limit",128000,"enable_network",false);
            var builder=HttpRequest.newBuilder(URI.create(baseUrl+"/submissions?base64_encoded=false&wait=true")).timeout(Duration.ofSeconds(20)).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)));
            if(!authToken.isBlank())builder.header("X-Auth-Token",authToken);
            var response=http.send(builder.build(),HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()!=200&&response.statusCode()!=201)return "JUDGE_UNAVAILABLE";
            return switch(mapper.readTree(response.body()).path("status").path("id").asInt()){
                case 3 -> "ACCEPTED";case 4 -> "WRONG_ANSWER";case 5 -> "TIME_LIMIT";case 6 -> "COMPILATION_ERROR";
                case 7,8,9,10,11,12,14 -> "RUNTIME_ERROR";default -> "JUDGE_UNAVAILABLE";
            };
        }catch(InterruptedException e){Thread.currentThread().interrupt();return "JUDGE_UNAVAILABLE";}catch(Exception e){return "JUDGE_UNAVAILABLE";}finally{slots.release();}
    }
    private String field(JsonNode result,String key){String s=result.path(key).asText("");return s.length()>65536?s.substring(0,65536):s;}
}
