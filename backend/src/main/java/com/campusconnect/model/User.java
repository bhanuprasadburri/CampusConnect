package com.campusconnect.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "institution_id", nullable = false)
    private String institutionId;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false, unique = true)
    private String username; // roll number or username

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    private String department;
    private String section;
    private Integer semester;
    private String assignedSubjectId;
    private Integer sessionVersion;
    private Integer failedLoginCount;
    private LocalDateTime lockedUntil;
    @Column(length=512) private String mfaSecretEncrypted;
    @Column(length=512) private String pendingMfaSecretEncrypted;
    private LocalDateTime pendingMfaExpiresAt;
    private Long lastTotpStep;

    @Builder.Default
    private String status = "ACTIVE";

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
