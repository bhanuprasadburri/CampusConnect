package com.campusconnect.controller;
import com.campusconnect.dto.ApiResponse;
import com.campusconnect.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequestMapping("/api/v1/payments") @RequiredArgsConstructor
public class PaymentController {
    private final PaymentService service;
    @GetMapping("/config") public ApiResponse<Map<String,Boolean>> config(){return ApiResponse.ok(Map.of("enabled",service.configured()));}
    @PostMapping("/fees/{feeId}/initiate") public ApiResponse<Map<String,String>> initiate(@AuthenticationPrincipal String username,@PathVariable String feeId){return ApiResponse.ok(service.initiate(username,feeId));}
    @PostMapping("/webhook") public ApiResponse<Void> webhook(@RequestBody byte[] body,@RequestHeader(value="X-Razorpay-Signature",required=false) String signature){service.webhook(body,signature);return ApiResponse.ok("Webhook accepted",null);}
}
