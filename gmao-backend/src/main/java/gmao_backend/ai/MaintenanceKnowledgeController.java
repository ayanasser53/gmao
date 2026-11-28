
package com.gmao.gmao_backend.ai;

import com.gmao.gmao_backend.security.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/ai/knowledge")
@RequiredArgsConstructor
public class MaintenanceKnowledgeController {

    private final MaintenanceKnowledgeService maintenanceKnowledgeService;
    private final CurrentUserProvider currentUserProvider;

    @GetMapping("/interventions")
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'ADMIN', 'SUPERVISOR', 'TECHNICIAN', 'SERVICE_PROVIDER')")
    public ResponseEntity<List<MaintenanceKnowledgeResponse>> getInterventions() {

        Long usineId = currentUserProvider.requireUsineId();

        List<MaintenanceKnowledgeResponse> interventions =
                maintenanceKnowledgeService.getCompletedInterventions(usineId);

        return ResponseEntity.ok(interventions);
    }
}
