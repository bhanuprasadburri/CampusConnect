package com.campusconnect.service;

import com.campusconnect.config.JwtTokenProvider;
import com.campusconnect.dto.AuthRequest;
import com.campusconnect.dto.AuthResponse;
import com.campusconnect.exception.UnauthorizedException;
import com.campusconnect.model.Institution;
import com.campusconnect.model.StudentProfile;
import com.campusconnect.model.User;
import com.campusconnect.model.Role;
import com.campusconnect.repository.InstitutionRepository;
import com.campusconnect.repository.StudentProfileRepository;
import com.campusconnect.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final InstitutionRepository institutionRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final MfaService mfa;

    private User verifyPassword(AuthRequest request) {
        // A single lock protects failure counters and TOTP replay prevention under concurrent logins.
        User user=userRepository.lockForLogin(request.getUsername()).orElseThrow(()->new UnauthorizedException("Invalid username or password"));
        if(!"ACTIVE".equals(user.getStatus()) || user.getLockedUntil()!=null&&user.getLockedUntil().isAfter(java.time.LocalDateTime.now()))throw new UnauthorizedException("Account unavailable or temporarily locked");
        if(!passwordEncoder.matches(request.getPassword(),user.getPasswordHash())){failed(user);throw new UnauthorizedException("Invalid username or password");}
        return user;
    }
    private void failed(User user) {
        int attempts=(user.getFailedLoginCount()==null?0:user.getFailedLoginCount())+1;
        if(attempts>=5){user.setLockedUntil(java.time.LocalDateTime.now().plusMinutes(15));attempts=0;}
        user.setFailedLoginCount(attempts);
        userRepository.save(user);
    }
    private void resetFailures(User user){user.setFailedLoginCount(0);user.setLockedUntil(null);userRepository.save(user);}
    @Transactional(noRollbackFor=UnauthorizedException.class)
    public AuthResponse login(AuthRequest request) {
        User user=verifyPassword(request);
        if(user.getMfaSecretEncrypted()!=null) {
            if(request.getOtp()==null||request.getOtp().isBlank())throw new UnauthorizedException("Authenticator code required");
            long step=mfa.verify(user.getMfaSecretEncrypted(),request.getOtp(),user.getLastTotpStep());
            if(step<0){failed(user);throw new UnauthorizedException("Invalid or already used authenticator code");}
            user.setLastTotpStep(step);
        } else if(mfa.required(user.getRole()))throw new UnauthorizedException("Authenticator enrollment required");
        resetFailures(user);

        StudentProfile student = studentProfileRepository.findByUser(user).orElse(null);
        if (user.getRole() == Role.ROLE_PARENT) {
            String parentName = studentProfileRepository
                    .findByGuardianEmailIgnoreCaseAndInstitutionId(user.getEmail(), user.getInstitutionId())
                    .stream()
                    .map(StudentProfile::getGuardianName)
                    .filter(name -> name != null && !name.isBlank())
                    .findFirst()
                    .orElse(user.getUsername());
            return createAuthResponse(user, null, parentName);
        }

        String studentId = student != null ? student.getId() : "";
        String fullName = student != null ? student.getFirstName() + " " + student.getLastName() : user.getUsername();

        return createAuthResponse(user, student, fullName);
    }

    private AuthResponse createAuthResponse(User user, StudentProfile student, String fullName) {
        String studentId = student != null ? student.getId() : "";

        Institution institution = institutionRepository.findById(user.getInstitutionId()).orElse(null);
        String institutionName = institution != null ? institution.getName() : "CampusConnect University";

        String token = jwtTokenProvider.generateToken(
                user.getUsername(),
                user.getRole().name(),
                user.getId(),
                studentId,
                user.getInstitutionId(),
                user.getSessionVersion()==null?0:user.getSessionVersion()
        );

        return AuthResponse.builder()
                .token(token)
                .tokenType("Bearer")
                .userId(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .role(user.getRole().name())
                .studentId(studentId)
                .institutionId(user.getInstitutionId())
                .institutionName(institutionName)
                .fullName(fullName)
                .build();
    }

    @Transactional(noRollbackFor=UnauthorizedException.class)
    public java.util.Map<String,String> setupMfa(AuthRequest request){
        User user=verifyPassword(request);
        if(user.getMfaSecretEncrypted()!=null)throw new com.campusconnect.exception.BadRequestException("Authenticator already configured; contact your college security office for recovery");
        String secret=mfa.newSecret();
        user.setPendingMfaSecretEncrypted(mfa.encrypt(secret));user.setPendingMfaExpiresAt(java.time.LocalDateTime.now().plusMinutes(10));userRepository.save(user);
        String label=java.net.URLEncoder.encode("CampusConnect:"+user.getUsername(),java.nio.charset.StandardCharsets.UTF_8);
        return java.util.Map.of("secret",secret,"uri","otpauth://totp/"+label+"?secret="+secret+"&issuer=CampusConnect&digits=6&period=30");
    }
    @Transactional(noRollbackFor=UnauthorizedException.class)
    public void confirmMfa(AuthRequest request){
        User user=verifyPassword(request);
        if(user.getMfaSecretEncrypted()!=null||user.getPendingMfaSecretEncrypted()==null||user.getPendingMfaExpiresAt()==null||!user.getPendingMfaExpiresAt().isAfter(java.time.LocalDateTime.now()))throw new com.campusconnect.exception.BadRequestException("Start enrollment again");
        long step=mfa.verify(user.getPendingMfaSecretEncrypted(),request.getOtp(),null);
        if(step<0){failed(user);throw new UnauthorizedException("Invalid authenticator code");}
        user.setMfaSecretEncrypted(user.getPendingMfaSecretEncrypted());user.setPendingMfaSecretEncrypted(null);user.setPendingMfaExpiresAt(null);user.setLastTotpStep(step);
        // Reject earlier tokens after enabling MFA.
        user.setSessionVersion((user.getSessionVersion()==null?0:user.getSessionVersion())+1);resetFailures(user);
    }
    @Transactional
    public void revokeSessions(String username){
        User user=userRepository.lockForLogin(username).orElseThrow(()->new UnauthorizedException("User not found"));
        user.setSessionVersion((user.getSessionVersion()==null?0:user.getSessionVersion())+1);userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public User getAuthenticatedUser(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new UnauthorizedException("User not found"));
    }

    @Transactional(readOnly = true)
    public StudentProfile getAuthenticatedStudent(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UnauthorizedException("User not found: " + username));
        return studentProfileRepository.findByUser(user)
                .orElseThrow(() -> new UnauthorizedException("Student profile not found for user: " + username));
    }
}
