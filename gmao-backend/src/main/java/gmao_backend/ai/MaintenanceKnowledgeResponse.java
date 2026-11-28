
package com.gmao.gmao_backend.ai;

import java.time.LocalDate;
import java.util.List;

public record MaintenanceKnowledgeResponse(
        Long usineId,
        Long activityId,
        Long taskId,
        Long equipmentId,
        String equipmentName,
        String equipmentCode,
        String problemDescription,
        String interventionDescription,
        LocalDate performedDate,
        String taskStatus,
        String activityStatus,
        boolean repairSuccessConfirmed,
        List<SparePartInfo> spareParts
) {
    public record SparePartInfo(
            Long id,
            String name,
            String code,
            int quantity
    ) {}
}