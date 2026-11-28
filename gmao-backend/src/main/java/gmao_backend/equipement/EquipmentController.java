
package com.gmao.gmao_backend.equipment;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import com.gmao.gmao_backend.storage.ServedDatabaseFile;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/equipment")
@RequiredArgsConstructor
public class EquipmentController {

    private final EquipmentService equipmentService;
    private final EquipmentDiagnosticAiService diagnosticAiService;

    // =====================================================
    // 1. Liste des equipements
    // =====================================================

    @GetMapping
    public ResponseEntity<List<EquipmentResponse>> findAll() {
        return ResponseEntity.ok(
                equipmentService.findAll()
        );
    }

    // =====================================================
    // 2. Consulter un equipement
    // =====================================================

    @GetMapping("/{id}")
    public ResponseEntity<EquipmentResponse> findById(
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(
                equipmentService.findById(id)
        );
    }

    // =====================================================
    // 3. Consulter l'image d'un equipement
    // =====================================================

    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> getImage(
            @PathVariable Long id
    ) {
        ServedDatabaseFile image = equipmentService.getImage(id);

        return ResponseEntity.ok()
                .contentType(
                        MediaType.parseMediaType(image.contentType())
                )
                .body(image.data());
    }

    // =====================================================
    // 4. Creer un equipement
    // =====================================================

    @PostMapping(
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<EquipmentResponse> create(
            @RequestPart("equipment")
            @Valid
            CreateEquipmentRequest request,

            @RequestPart(
                    value = "image",
                    required = false
            )
            MultipartFile image
    ) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(
                        equipmentService.create(
                                request,
                                image
                        )
                );
    }

    // =====================================================
    // 5. Modifier un equipement
    // =====================================================

    @PutMapping(
            value = "/{id}",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<EquipmentResponse> update(
            @PathVariable Long id,

            @RequestPart("equipment")
            @Valid
            UpdateEquipmentRequest request,

            @RequestPart(
                    value = "image",
                    required = false
            )
            MultipartFile image
    ) {
        return ResponseEntity.ok(
                equipmentService.update(
                        id,
                        request,
                        image
                )
        );
    }

    // =====================================================
    // 6. Supprimer un equipement
    // =====================================================

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id
    ) {
        equipmentService.delete(id);

        return ResponseEntity
                .noContent()
                .build();
    }

    // =====================================================
    // 7. Diagnostic IA d'un equipement
    // =====================================================

    public record DiagnosticRequest(String question) {}

    @PreAuthorize("hasAnyRole('SUPERADMIN', 'ADMIN', 'SUPERVISOR', 'TECHNICIAN')")
    @PostMapping(
            value = "/{id}/diagnostic",
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<Map<String, Object>> diagnostic(
            @PathVariable Long id,
            @RequestBody DiagnosticRequest request,
            Authentication authentication
    ) {

        // Verifier que l'utilisateur est authentifie
        if (authentication == null ||
                !authentication.isAuthenticated()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentification requise."
            );
        }

        // Verifier la question
        if (request == null ||
                request.question() == null ||
                request.question().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La question est obligatoire."
            );
        }

        String question = request.question().trim();

        if (question.length() > 2000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La question est trop longue."
            );
        }

        // Charger l'equipement depuis MySQL
        Equipment equipment = equipmentService.getEquipmentForDiagnostic(id);

        // Verifier l'usine
        if (equipment.getUsine() == null ||
                equipment.getUsine().getId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "L'equipement n'est associe a aucune usine."
            );
        }

        Long usineId = equipment.getUsine().getId();

        // Recuperer le code reel de l'equipement
        String equipmentCode = equipment.getItemCode();

        if (equipmentCode == null ||
                equipmentCode.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Le code de l'equipement est manquant."
            );
        }

        // Envoyer les informations a FastAPI
        Map<String, Object> result =
                diagnosticAiService.diagnostiquer(
                        question,
                        usineId,
                        equipment.getId(),
                        equipmentCode.trim()
                );

        if (result == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Aucune reponse du service IA."
            );
        }

        // Retourner le diagnostic et les sources a React
        return ResponseEntity.ok(result);
    }
}
