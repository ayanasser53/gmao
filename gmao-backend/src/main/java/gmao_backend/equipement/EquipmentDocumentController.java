
package com.gmao.gmao_backend.equipment;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/equipment/{equipmentId}/documents")
@RequiredArgsConstructor
public class EquipmentDocumentController {

    private final EquipmentDocumentService documentService;

    // =====================================================
    // 1. DTO : réponse contenant les informations du PDF
    // =====================================================

    public record DocumentResponse(
            Long id,
            String name,
            String type,
            Long size,
            String indexStatus,
            String indexError
    ) {
        public static DocumentResponse from(
                EquipmentDocument document
        ) {
            return new DocumentResponse(
                    document.getId(),
                    document.getFileName(),
                    document.getContentType(),
                    document.getFileSize(),
                    document.getIndexStatus() == null ? "NON_INDEXE" : document.getIndexStatus(),
                    document.getIndexError()
            );
        }
    }

    // =====================================================
    // 2. Lister les documents d'un équipement
    // =====================================================

    @GetMapping
    public ResponseEntity<List<DocumentResponse>> findAll(
            @PathVariable Long equipmentId
    ) {
        return ResponseEntity.ok(
                documentService.findAll(equipmentId)
                        .stream()
                        .map(DocumentResponse::from)
                        .toList()
        );
    }

    @GetMapping("/{documentId}/indexation")
    public ResponseEntity<EquipmentDocumentService.IndexationResponse> indexation(
            @PathVariable Long equipmentId, @PathVariable Long documentId) {
        return ResponseEntity.ok(documentService.getIndexation(equipmentId, documentId));
    }

    // =====================================================
    // 3. Ajouter un PDF dans MySQL
    //    puis déclencher son indexation RAG
    // =====================================================

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentResponse> upload(
            @PathVariable Long equipmentId,
            @RequestParam("file") MultipartFile file
    ) {
        EquipmentDocument document =
                documentService.upload(equipmentId, file);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(DocumentResponse.from(document));
    }

    // =====================================================
    // 4. Télécharger un PDF existant
    // =====================================================

    @GetMapping("/{documentId}")
    public ResponseEntity<byte[]> download(
            @PathVariable Long equipmentId,
            @PathVariable Long documentId
    ) {
        EquipmentDocument document =
                documentService.findById(
                        equipmentId,
                        documentId
                );

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"document.pdf\""
                )
                .header("X-Content-Type-Options", "nosniff")
                .body(document.getData());
    }

    // =====================================================
    // 5. Réindexer un PDF déjà enregistré dans MySQL
    //    vers FastAPI et ChromaDB
    // =====================================================


@PreAuthorize("hasAnyRole('SUPERADMIN', 'ADMIN')")
@PostMapping("/{documentId}/reindex")
public ResponseEntity<Void> reindex(
        @PathVariable Long equipmentId,
        @PathVariable Long documentId
) {
    documentService.reindexDocument(
            equipmentId,
            documentId
    );

    return ResponseEntity.accepted().build();
}


    // =====================================================
    // 6. Supprimer un document de MySQL
    // =====================================================

    @DeleteMapping("/{documentId}")
    public ResponseEntity<Void> delete(
            @PathVariable Long equipmentId,
            @PathVariable Long documentId
    ) {
        documentService.delete(
                equipmentId,
                documentId
        );

        return ResponseEntity.noContent().build();
    }
}
