
package com.gmao.gmao_backend.ai;

import com.gmao.gmao_backend.equipment.EquipmentDiagnosticAiService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/ai")
public class AiChatController {

    private final EquipmentDiagnosticAiService aiService;

    public AiChatController(EquipmentDiagnosticAiService aiService) {
        this.aiService = aiService;
    }

    @PostMapping("/chat")
    @PreAuthorize(
        "hasAnyAuthority(" +
        "'ROLE_ADMIN'," +
        "'ROLE_SUPERADMIN'," +
        "'ROLE_SUPERVISOR'," +
        "'ROLE_TECHNICIAN'," +
        "'ROLE_SERVICE_PROVIDER')"
    )
    public ResponseEntity<Map<String, Object>> chat(
            @RequestBody ChatMessageRequest request
    ) {
        return ResponseEntity.ok(
            aiService.discuter(request.question())
        );
    }

    public record ChatMessageRequest(String question) {
    }
}
