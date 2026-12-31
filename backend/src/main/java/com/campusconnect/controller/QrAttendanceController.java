package com.campusconnect.controller;
import com.campusconnect.dto.ApiResponse;
import com.campusconnect.service.QrAttendanceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequiredArgsConstructor
public class QrAttendanceController {
    private final QrAttendanceService qr;
    public record Issue(@NotBlank String subjectId,@Min(1) @Max(12) int period){}
    public record Scan(@NotBlank @Size(max=4000) String token){}
    @PostMapping("/api/v1/staff/attendance/qr") public ApiResponse<Map<String,Object>> issue(@AuthenticationPrincipal String user,@Valid @RequestBody Issue input){return ApiResponse.ok(qr.issue(user,input.subjectId(),input.period()));}
    @PostMapping("/api/v1/student/attendance/qr") public ApiResponse<Map<String,Boolean>> scan(@AuthenticationPrincipal String user,@Valid @RequestBody Scan input){boolean created=qr.scan(user,input.token());return ApiResponse.ok(created?"Attendance recorded":"Attendance already recorded",Map.of("recorded",created));}
}
