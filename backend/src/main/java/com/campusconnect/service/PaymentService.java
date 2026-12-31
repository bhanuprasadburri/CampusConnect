package com.campusconnect.service;

import com.campusconnect.exception.BadRequestException;
import com.campusconnect.exception.ResourceNotFoundException;
import com.campusconnect.model.*;
import com.campusconnect.repository.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

@Service
public class PaymentService {
    private final FeeRecordRepository fees;
    private final AuthService auth;
    private final AuditEventRepository audits;
    private final NotificationRepository notifications;
    private final ObjectMapper mapper;
    private final String key,secret,webhookSecret;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(7)).build();

    public PaymentService(FeeRecordRepository fees,AuthService auth,AuditEventRepository audits,NotificationRepository notifications,ObjectMapper mapper,
        @Value("${app.razorpay.key-id:}") String key,@Value("${app.razorpay.key-secret:}") String secret,@Value("${app.razorpay.webhook-secret:}") String webhookSecret) {
        this.fees=fees;this.auth=auth;this.audits=audits;this.notifications=notifications;this.mapper=mapper;this.key=key;this.secret=secret;this.webhookSecret=webhookSecret;
    }
    public boolean configured(){return !key.isBlank()&&!secret.isBlank()&&!webhookSecret.isBlank();}
    private FeeRecord get(String id){return fees.lockById(id).orElseThrow(()->new ResourceNotFoundException("Fee record not found"));}
    @Transactional
    public Map<String,String> initiate(String username,String feeId) {
        User user=auth.getAuthenticatedUser(username);FeeRecord fee=get(feeId);var student=fee.getStudent();
        boolean owner=user.getRole()==Role.ROLE_STUDENT&&student.getUser().getId().equals(user.getId());
        boolean guardian=user.getRole()==Role.ROLE_PARENT&&user.getEmail().equalsIgnoreCase(student.getGuardianEmail());
        if(!user.getInstitutionId().equals(student.getInstitutionId())||!(owner||guardian))throw new ResourceNotFoundException("Fee record not found");
        if("PAID".equals(fee.getStatus()))throw new BadRequestException("This fee is already paid");
        if(!configured())throw new BadRequestException("Payment gateway is not configured. Contact the accounts office.");
        if(fee.getProviderCheckoutUrl()!=null)return Map.of("checkoutUrl",fee.getProviderCheckoutUrl());
        long paise=fee.getAmount().movePointRight(2).longValueExact();
        if(paise<=0)throw new BadRequestException("Invalid fee amount");
        try{
            String basic=Base64.getEncoder().encodeToString((key+":"+secret).getBytes(StandardCharsets.UTF_8));
            var payload=Map.of("amount",paise,"currency","INR","accept_partial",false,"reference_id",fee.getId(),"description","CampusConnect fee","notify",Map.of("sms",false,"email",false),"reminder_enable",false);
            var request=HttpRequest.newBuilder(URI.create("https://api.razorpay.com/v1/payment_links")).header("Authorization","Basic "+basic).header("Content-Type","application/json").timeout(Duration.ofSeconds(15)).POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload))).build();
            var response=http.send(request,HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()!=200&&response.statusCode()!=201)throw new BadRequestException("Payment link unavailable. Contact the accounts office if a link was already created.");
            var link=mapper.readTree(response.body());
            String id=link.path("id").asText(),url=link.path("short_url").asText();
            URI uri=URI.create(url);
            if(!id.startsWith("plink_")||!"https".equals(uri.getScheme())||!Set.of("rzp.io","razorpay.com").contains(uri.getHost())||!fee.getId().equals(link.path("reference_id").asText())||link.path("amount").asLong()!=paise)throw new BadRequestException("Invalid payment provider response");
            fee.setProviderLinkId(id);fee.setProviderCheckoutUrl(url);fees.save(fee);
            return Map.of("checkoutUrl",url);
        }catch(BadRequestException e){throw e;}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new BadRequestException("Payment link request interrupted");}
        catch(Exception e){throw new BadRequestException("Payment link could not be created. No fee status was changed.");}
    }
    @Transactional
    public void webhook(byte[] body,String signature){
        if(webhookSecret.isBlank()||signature==null||body.length>262144)throw new AccessDeniedException("Unverified webhook");
        try{
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            byte[] expected=mac.doFinal(body);
            byte[] supplied=HexFormat.of().parseHex(signature);
            if(!MessageDigest.isEqual(expected,supplied))throw new AccessDeniedException("Unverified webhook");
            JsonNode event=mapper.readTree(body);
            if(!"payment_link.paid".equals(event.path("event").asText()))return;
            JsonNode link=event.path("payload").path("payment_link").path("entity");
            FeeRecord fee=get(link.path("reference_id").asText());
            String order=link.path("order_id").asText();
            long paise=fee.getAmount().movePointRight(2).longValueExact();
            if(fee.getProviderLinkId()==null||!fee.getProviderLinkId().equals(link.path("id").asText())||!"paid".equals(link.path("status").asText())||!"INR".equals(link.path("currency").asText())||link.path("amount_paid").asLong()!=paise||link.path("amount").asLong()!=paise||order.isBlank())throw new BadRequestException("Payment verification failed");
            if("PAID".equals(fee.getStatus())){
                if(order.equals(fee.getProviderOrderId()))return;
                throw new BadRequestException("Fee already reconciled; contact accounts for duplicate payment");
            }
            fee.setProviderOrderId(order);fee.setStatus("PAID");fee.setPaidAt(LocalDateTime.now());
            fee.setReceiptNo("CC-"+fee.getId());fees.saveAndFlush(fee);
            var student=fee.getStudent();
            audits.save(AuditEvent.builder().institutionId(student.getInstitutionId()).actor("RAZORPAY_WEBHOOK").action("FEE_PAID").entityId(fee.getId()).detail(order).build());
            notifications.save(Notification.builder().user(student.getUser()).title("Fee payment confirmed").message(fee.getCategory()+" has been paid.").category("FEE").actionUrl("/fees").build());
        }catch(AccessDeniedException|BadRequestException|ResourceNotFoundException e){throw e;}
        catch(Exception e){throw new BadRequestException("Invalid payment webhook");}
    }
}
