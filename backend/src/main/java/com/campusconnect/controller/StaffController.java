package com.campusconnect.controller;

import com.campusconnect.dto.ApiResponse;
import com.campusconnect.service.StaffService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController @RequestMapping("/api/v1/staff") @RequiredArgsConstructor
public class StaffController {
    private final StaffService service;
    @GetMapping("/overview") public ApiResponse<Map<String,Object>> overview(@AuthenticationPrincipal String user){return ApiResponse.ok(service.overview(user));}
    @PostMapping("/attendance") public ApiResponse<Void> attendance(@AuthenticationPrincipal String user,@Valid @RequestBody StaffService.AttendanceInput input){service.markAttendance(user,input);return ApiResponse.ok("Attendance saved",null);}
    @PostMapping("/notices") public ApiResponse<Void> notice(@AuthenticationPrincipal String user,@Valid @RequestBody StaffService.NoticeInput input){service.publishNotice(user,input);return ApiResponse.ok("Notice published",null);}
    @PostMapping("/drives") public ApiResponse<Void> drive(@AuthenticationPrincipal String user,@Valid @RequestBody StaffService.DriveInput input){service.addDrive(user,input);return ApiResponse.ok("Drive created",null);}
    @PatchMapping("/applications/{id}") public ApiResponse<Void> application(@AuthenticationPrincipal String user,@PathVariable String id,@Valid @RequestBody StaffService.StatusInput input){service.updateApplication(user,id,input);return ApiResponse.ok("Application updated",null);}
    @PatchMapping("/requests/{id}") public ApiResponse<Void> request(@AuthenticationPrincipal String user,@PathVariable String id,@Valid @RequestBody StaffService.StatusInput input){service.resolveRequest(user,id,input);return ApiResponse.ok("Request updated",null);}
    @PatchMapping("/submissions/{id}") public ApiResponse<Void> grade(@AuthenticationPrincipal String user,@PathVariable String id,@Valid @RequestBody StaffService.GradeInput input){service.grade(user,id,input);return ApiResponse.ok("Grade saved",null);}
    @PostMapping("/guardian-links") public ApiResponse<Void> ward(@AuthenticationPrincipal String user,@Valid @RequestBody StaffService.WardInput input){service.linkWard(user,input);return ApiResponse.ok("Guardian link verified",null);}
    @PostMapping("/accounts") public ApiResponse<Void> account(@AuthenticationPrincipal String user,@Valid @RequestBody StaffService.StaffInput input){service.createAccount(user,input);return ApiResponse.ok("Account created",null);}
    @PatchMapping("/projects/{id}") public ApiResponse<Void> project(@AuthenticationPrincipal String user,@PathVariable String id,@Valid @RequestBody StaffService.StatusInput input){service.reviewProject(user,id,input);return ApiResponse.ok("Project reviewed",null);}
    @PostMapping("/marks") public ApiResponse<Void> marks(@AuthenticationPrincipal String user,@Valid @RequestBody StaffService.MarksInput input){service.enterMarks(user,input);return ApiResponse.ok("Marks entered for verification",null);}
    @PatchMapping("/marks/{id}") public ApiResponse<Void> verify(@AuthenticationPrincipal String user,@PathVariable String id){service.verifyMarks(user,id);return ApiResponse.ok("Marks verified and published",null);}
    @PostMapping("/timetable") public ApiResponse<Void> timetable(@AuthenticationPrincipal String user,@Valid @RequestBody StaffService.SlotInput input){service.addSlot(user,input);return ApiResponse.ok("Timetable slot created",null);}
}
