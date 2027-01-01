package com.campusconnect.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "audit_events", indexes = @Index(columnList = "institution_id,created_at"))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class AuditEvent {
    @Id @GeneratedValue(strategy=GenerationType.UUID)
    private String id;
    @Column(nullable=false) private String institutionId;
    @Column(nullable=false) private String actor;
    @Column(nullable=false) private String action;
    @Column(nullable=false) private String entityId;
    @Column(length=2000) private String detail;
    @Builder.Default private Instant createdAt=Instant.now();
}
