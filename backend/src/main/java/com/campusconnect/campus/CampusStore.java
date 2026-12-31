package com.campusconnect.campus;

import com.campusconnect.campus.CampusRecords.ScopedRecord;
import com.campusconnect.exception.ResourceNotFoundException;
import jakarta.persistence.*;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class CampusStore {
    @PersistenceContext private EntityManager em;
    private <T extends ScopedRecord> String name(Class<T> type) { return em.getMetamodel().entity(type).getName(); }
    public <T extends ScopedRecord> List<T> list(Class<T> type,String institution) {
        return em.createQuery("select r from "+name(type)+" r where r.institutionId=:institution order by r.createdAt desc",type)
            .setParameter("institution",institution).getResultList();
    }
    public <T extends ScopedRecord> T byId(Class<T> type,String institution,String id,boolean lock) {
        var query=em.createQuery("select r from "+name(type)+" r where r.institutionId=:institution and r.id=:id",type)
            .setParameter("institution",institution).setParameter("id",id);
        if(lock)query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        return query.getResultStream().findFirst().orElseThrow(()->new ResourceNotFoundException("Record not found"));
    }
    public <T extends ScopedRecord> T add(String institution,T data) {
        data.institutionId=institution; em.persist(data); em.flush(); return data;
    }
    public void flush(){em.flush();}
    /** Serializes scarce-capacity allocations by institution, including new rows. */
    public void lockInstitution(String id) {
        if(em.find(com.campusconnect.model.Institution.class,id,LockModeType.PESSIMISTIC_WRITE)==null)
            throw new ResourceNotFoundException("Institution not found");
    }
}
