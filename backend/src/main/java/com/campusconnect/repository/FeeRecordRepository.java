package com.campusconnect.repository;

import com.campusconnect.model.FeeRecord;
import com.campusconnect.model.StudentProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FeeRecordRepository extends JpaRepository<FeeRecord, String> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select f from FeeRecord f where f.id = :id")
    java.util.Optional<FeeRecord> lockById(@org.springframework.data.repository.query.Param("id") String id);
    List<FeeRecord> findByStudentOrderByDueDateAsc(StudentProfile student);
}
