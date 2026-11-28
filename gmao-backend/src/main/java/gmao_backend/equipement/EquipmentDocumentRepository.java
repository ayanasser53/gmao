
package com.gmao.gmao_backend.equipment;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public interface EquipmentDocumentRepository
        extends JpaRepository<EquipmentDocument, Long> {

    List<EquipmentDocument> findByEquipmentId(Long equipmentId);

    // afterCommit must use a new transaction; the upload transaction is finished.
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query("update EquipmentDocument d set d.indexJobId = :jobId, d.indexStatus = :status, d.indexError = :error where d.id = :id")
    void updateIndexation(@Param("id") Long id, @Param("jobId") String jobId,
                          @Param("status") String status, @Param("error") String error);

    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query("update EquipmentDocument d set d.indexStatus = :status, d.indexError = :error where d.id = :id and d.indexJobId = :jobId")
    void updateJobStatus(@Param("id") Long id, @Param("jobId") String jobId,
                         @Param("status") String status, @Param("error") String error);
}
