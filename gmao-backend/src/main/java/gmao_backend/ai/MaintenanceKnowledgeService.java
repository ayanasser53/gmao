
package com.gmao.gmao_backend.ai;

import com.gmao.gmao_backend.activity.Activity;
import com.gmao.gmao_backend.activity.ActivityRepository;
import com.gmao.gmao_backend.activity.ActivitySparePart;
import com.gmao.gmao_backend.activity.ActivitySparePartRepository;
import com.gmao.gmao_backend.activity.ActivityStatus;
import com.gmao.gmao_backend.equipment.Equipment;
import com.gmao.gmao_backend.sparepart.SparePart;
import com.gmao.gmao_backend.task.Task;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class MaintenanceKnowledgeService {

    private final ActivityRepository activityRepository;
    private final ActivitySparePartRepository activitySparePartRepository;

    public MaintenanceKnowledgeService(
            ActivityRepository activityRepository,
            ActivitySparePartRepository activitySparePartRepository
    ) {
        this.activityRepository = activityRepository;
        this.activitySparePartRepository = activitySparePartRepository;
    }

    @Transactional(readOnly = true)
    public List<MaintenanceKnowledgeResponse> getCompletedInterventions(Long usineId) {

        if (usineId == null) {
            throw new IllegalArgumentException("L'identifiant de l'usine est obligatoire.");
        }

        List<Activity> activities =
                activityRepository.findByStatusAndUsineId(ActivityStatus.DONE, usineId);

        return activities.stream()
                .filter(activity -> activity.getTask() != null)
                .filter(activity -> activity.getTask().getEquipment() != null)
                .map(activity -> toKnowledgeResponse(activity, usineId))
                .toList();
    }

    private MaintenanceKnowledgeResponse toKnowledgeResponse(
        Activity activity,
        Long usineId
) {
        Task task = activity.getTask();
        Equipment equipment = task.getEquipment();

        List<ActivitySparePart> activityParts =
                activitySparePartRepository.findByActivityId(activity.getId());

        List<MaintenanceKnowledgeResponse.SparePartInfo> spareParts =
                activityParts.stream()
                        .filter(item -> item.getSparePart() != null)
                        .map(item -> {
                            SparePart part = item.getSparePart();

                            return new MaintenanceKnowledgeResponse.SparePartInfo(
                                    part.getId(),
                                    part.getName(),
                                    part.getCode(),
                                    item.getQuantity()
                            );
                        })
                        .toList();

        return new MaintenanceKnowledgeResponse(
        usineId,
        activity.getId(),
        task.getId(),
        equipment.getId(),
        equipment.getName(),
        equipment.getItemCode(),
        task.getDescription(),
        activity.getDescription(),
        activity.getPerformedDate(),
        task.getStatus() != null ? task.getStatus().name() : null,
        activity.getStatus() != null ? activity.getStatus().name() : null,
        false,
        spareParts
);
    }
}
