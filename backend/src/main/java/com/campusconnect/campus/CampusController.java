package com.campusconnect.campus;

import com.campusconnect.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController @RequiredArgsConstructor
@RequestMapping("/api/v1")
public class CampusController {
    private final CampusServices campus;
    private final AdmissionsService admissions;
    private final CareersService careers;
    private final LearningService learning;
    private final AcademicOperations academic;
    private final CodingService coding;
    private final AdvancedService advanced;
    private final BulkStudentImport imports;
    @GetMapping("/public/admissions/{code}")
    public ApiResponse<Map<String,Object>> intake(@PathVariable String code){return ApiResponse.ok(admissions.available(code));}
    @PostMapping("/public/admissions/{code}/apply")
    public ApiResponse<Map<String,Object>> apply(@PathVariable String code,@RequestBody Map<String,Object> data){return ApiResponse.ok(admissions.apply(code,data));}
    @PostMapping("/public/admissions/{code}/track")
    public ApiResponse<Map<String,Object>> track(@PathVariable String code,@RequestBody Map<String,Object> data){return ApiResponse.ok(admissions.track(code,data));}
    @GetMapping("/public/documents/{code}/{verification}")
    public ApiResponse<Map<String,Object>> verify(@PathVariable String code,@PathVariable String verification){return ApiResponse.ok(academic.verify(code,verification));}
    @GetMapping("/campus/{module}")
    public ApiResponse<Map<String,Object>> overview(@AuthenticationPrincipal String username,@PathVariable String module){
        return ApiResponse.ok(switch(module){
            case "admissions" -> admissions.overview(username);
            case "alumni","recruitment" -> careers.overview(username,module);
            case "learning" -> learning.overview(username);
            case "coding-challenges" -> coding.overview(username);
            case "project-progress","master-data","accreditation","insights","payroll" -> advanced.overview(username,module);
            case "exam-office","documents","finance","system" -> academic.overview(username,module);
            default -> campus.overview(username,module);
        });
    }
    @PostMapping("/campus/{module}/{action}")
    public ApiResponse<Map<String,Object>> action(@AuthenticationPrincipal String username,@PathVariable String module,@PathVariable String action,@RequestBody Map<String,Object> data){
        return ApiResponse.ok(switch(module){
            case "admissions" -> admissions.action(username,action,data);
            case "alumni","recruitment" -> careers.action(username,module,action,data);
            case "learning" -> learning.action(username,action,data);
            case "coding-challenges" -> coding.action(username,action,data);
            case "master-data" -> action.equals("import-preview")||action.equals("import-commit")?imports.run(username,data,action.equals("import-commit")):advanced.action(username,module,action,data);
            case "project-progress","accreditation","insights","payroll" -> advanced.action(username,module,action,data);
            case "exam-office","documents","finance","system" -> academic.action(username,module,action,data);
            default -> campus.action(username,module,action,data);
        });
    }
    @PostMapping("/learning/assessment/{id}/start")
    public ApiResponse<Map<String,Object>> start(@AuthenticationPrincipal String username,@PathVariable String id){return ApiResponse.ok(learning.start(username,id));}
    @PostMapping("/learning/attempt/{id}/{action}")
    public ApiResponse<Map<String,Object>> attempt(@AuthenticationPrincipal String username,@PathVariable String id,@PathVariable String action,@RequestBody Map<String,Object> data){return ApiResponse.ok(learning.attempt(username,id,action,data));}
}
