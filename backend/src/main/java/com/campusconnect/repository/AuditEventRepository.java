package com.campusconnect.repository;
import com.campusconnect.model.AuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface AuditEventRepository extends JpaRepository<AuditEvent,String> {
    List<AuditEvent> findTop100ByInstitutionIdOrderByCreatedAtDesc(String institutionId);
}
