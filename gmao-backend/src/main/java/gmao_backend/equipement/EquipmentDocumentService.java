
package com.gmao.gmao_backend.equipment;

import com.gmao.gmao_backend.exception.ResourceNotFoundException;
import com.gmao.gmao_backend.security.CurrentUserProvider;

import lombok.RequiredArgsConstructor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

@Service
@RequiredArgsConstructor
public class EquipmentDocumentService {

    private static final long MAX_FILE_SIZE = 50L * 1024 * 1024;

    private static final Logger log =
            LoggerFactory.getLogger(EquipmentDocumentService.class);

    private final EquipmentDocumentRepository documentRepository;
    private final EquipmentRepository equipmentRepository;
    private final CurrentUserProvider currentUserProvider;

    // Service de communication avec FastAPI
    private final EquipmentDocumentRagService equipmentDocumentRagService;

    // =====================================================
    // 1. Vérifier l'accès à l'équipement
    // =====================================================

    private Equipment findAuthorizedEquipment(Long equipmentId) {
        return equipmentRepository
                .findByIdAndUsineId(
                        equipmentId,
                        currentUserProvider.requireUsineId()
                )
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Équipement introuvable."
                        )
                );
    }

    // =====================================================
    // 2. Ajouter un PDF et déclencher son indexation RAG
    // =====================================================

    @Transactional
    public EquipmentDocument upload(
            Long equipmentId,
            MultipartFile file
    ) {
        Equipment equipment = findAuthorizedEquipment(equipmentId);

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Le fichier est vide."
            );
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Le fichier dépasse 50 Mo."
            );
        }

        String fileName = file.getOriginalFilename();

        if (fileName == null ||
                !fileName.toLowerCase().endsWith(".pdf")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Seuls les fichiers PDF sont acceptés."
            );
        }

        fileName = fileName.replace("\\", "/");
        fileName = fileName.substring(fileName.lastIndexOf('/') + 1);

        if (fileName.length() > 255) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Nom de fichier trop long."
            );
        }

        try {
            byte[] bytes = file.getBytes();

            // Vérifier la signature PDF
            if (bytes.length < 5 ||
                    bytes[0] != '%' ||
                    bytes[1] != 'P' ||
                    bytes[2] != 'D' ||
                    bytes[3] != 'F' ||
                    bytes[4] != '-') {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Le contenu n'est pas un PDF valide."
                );
            }

            EquipmentDocument document = new EquipmentDocument();

            document.setEquipment(equipment);
            document.setFileName(fileName);
            document.setContentType("application/pdf");
            document.setFileSize((long) bytes.length);
            document.setData(bytes);

            // Étape A : enregistrer le PDF dans MySQL
            EquipmentDocument savedDocument =
                    documentRepository.save(document);

            Long documentId = savedDocument.getId();
            Long usineId = currentUserProvider.requireUsineId();
            final String indexedFileName = fileName;

            // Étape B : indexer après validation de la transaction MySQL
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {

                        @Override
                        public void afterCommit() {

                            log.info(
                                    "DEBUG RAG : transaction MySQL validée, "
                                    + "début indexation document {}",
                                    documentId
                            );

                            try {
                                EquipmentDocumentRagService.IndexJob job = equipmentDocumentRagService.indexDocument(
                                        documentId,
                                        equipmentId,
                                        usineId,
                                        indexedFileName,
                                        bytes
                                );
                                documentRepository.updateIndexation(documentId, job.jobId(), job.status(), null);
                                savedDocument.setIndexJobId(job.jobId());
                                savedDocument.setIndexStatus(job.status());

                                log.info(
                                        "Indexation RAG mise en attente pour le document {}",
                                        documentId
                                );

                            } catch (Exception exception) {
                                documentRepository.updateIndexation(documentId, null, "ERREUR",
                                        "Impossible de demarrer l'indexation IA. Veuillez reessayer.");
                                savedDocument.setIndexStatus("ERREUR");
                                savedDocument.setIndexError("Impossible de demarrer l'indexation IA. Veuillez reessayer.");
                                log.error(
                                        "Indexation RAG échouée pour le document {}. "
                                        + "Le PDF reste enregistré dans MySQL.",
                                        documentId,
                                        exception
                                );
                            }
                        }
                    }
            );

            return savedDocument;

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Impossible de lire le fichier PDF.",
                    exception
            );
        }
    }

    // =====================================================
    // 3. Lister les documents d'un équipement
    // =====================================================

    @Transactional(readOnly = true)
    public List<EquipmentDocument> findAll(Long equipmentId) {

        findAuthorizedEquipment(equipmentId);

        return documentRepository.findByEquipmentId(equipmentId);
    }

    // =====================================================
    // 4. Récupérer un document existant
    // =====================================================

    @Transactional(readOnly = true)
    public EquipmentDocument findById(
            Long equipmentId,
            Long documentId
    ) {
        findAuthorizedEquipment(equipmentId);

        EquipmentDocument document = documentRepository
                .findById(documentId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Document introuvable."
                        )
                );

        if (!document.getEquipment().getId().equals(equipmentId)) {
            throw new ResourceNotFoundException(
                    "Document introuvable."
            );
        }

        return document;
    }

    // =====================================================
    // 5. Réindexer un PDF déjà enregistré dans MySQL
    // =====================================================

    @Transactional
    public void reindexDocument(
            Long equipmentId,
            Long documentId
    ) {

        // Vérifier l'accès au document
        EquipmentDocument document = findById(
                equipmentId,
                documentId
        );

        // Récupérer l'usine de l'utilisateur autorisé
        Long usineId = currentUserProvider.requireUsineId();

        // Récupérer les octets du PDF depuis MySQL
        byte[] pdfBytes = document.getData();

        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Le document PDF est vide."
            );
        }

        log.info(
                "Début réindexation RAG du document {} "
                + "pour l'équipement {}",
                documentId,
                equipmentId
        );

        try {
            // Envoyer le PDF existant à FastAPI
            EquipmentDocumentRagService.IndexJob job = equipmentDocumentRagService.indexDocument(
                    document.getId(),
                    equipmentId,
                    usineId,
                    document.getFileName(),
                    pdfBytes
            );
            document.setIndexJobId(job.jobId());
            document.setIndexStatus(job.status());
            document.setIndexError(null);

            log.info(
                    "Réindexation RAG mise en attente pour le document {}",
                    documentId
            );

        } catch (Exception exception) {

            log.error(
                    "Réindexation RAG échouée pour le document {}",
                    documentId,
                    exception
            );

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Impossible de réindexer le document dans l'assistant IA.",
                    exception
            );
        }
    }

    public record IndexationResponse(String jobId, String status, String error) {}

    public IndexationResponse getIndexation(Long equipmentId, Long documentId) {
        EquipmentDocument document = findById(equipmentId, documentId);
        String jobId = document.getIndexJobId();
        String status = document.getIndexStatus();
        if (jobId != null && ("EN_ATTENTE".equals(status) || "EN_COURS".equals(status))) {
            try {
                EquipmentDocumentRagService.IndexJob job = equipmentDocumentRagService.getJob(jobId);
                documentRepository.updateJobStatus(documentId, jobId, job.status(), job.error());
                return new IndexationResponse(jobId, job.status(), job.error());
            } catch (Exception exception) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Etat d'indexation IA temporairement indisponible.", exception);
            }
        }
        return new IndexationResponse(jobId, status == null ? "NON_INDEXE" : status, document.getIndexError());
    }

    // =====================================================
    // 6. Supprimer un document
    // =====================================================

    @Transactional
    public void delete(
            Long equipmentId,
            Long documentId
    ) {
        EquipmentDocument document = findById(
                equipmentId,
                documentId
        );

        try {
            equipmentDocumentRagService.deleteDocument(
                    documentId, equipmentId, currentUserProvider.requireUsineId());
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Suppression IA impossible. Le document est conserve pour permettre un nouvel essai.", exception);
        }
        documentRepository.delete(document);
    }
}
