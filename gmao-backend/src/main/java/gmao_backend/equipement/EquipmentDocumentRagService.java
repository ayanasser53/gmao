
package com.gmao.gmao_backend.equipment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Objects;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.web.client.RestClientResponseException;

@Service
public class EquipmentDocumentRagService {

    private final RestClient restClient;
    private final String internalKey;

    public record IndexJob(@JsonProperty("job_id") String jobId, String status, String error) {}

    public IndexJob getJob(String jobId) {
        try {
            IndexJob job = restClient.get()
                    .uri("/rag/index-equipment-document/jobs/{jobId}", jobId)
                    .header("X-Internal-Key", internalKey)
                    .retrieve().body(IndexJob.class);
            if (job == null || job.status() == null) {
                throw new IllegalStateException("Etat d'indexation invalide.");
            }
            return new IndexJob(jobId, job.status(),
                    "ERREUR".equals(job.status()) ? "L'indexation a echoue. Veuillez reessayer." : null);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                return new IndexJob(jobId, "INCONNU",
                        "Etat perdu apres un redemarrage du service IA. Reindexation necessaire.");
            }
            throw exception;
        }
    }

    public void deleteDocument(Long documentId, Long equipmentId, Long usineId) {
        if (internalKey == null || internalKey.isBlank()) {
            throw new IllegalStateException("AI_INTERNAL_KEY n'est pas configuree.");
        }
        restClient.delete()
                .uri(uri -> uri.path("/rag/equipment-documents/{documentId}")
                        .queryParam("equipment_id", equipmentId)
                        .queryParam("usine_id", usineId)
                        .build(documentId))
                .header("X-Internal-Key", internalKey)
                .retrieve().toBodilessEntity();
    }

    // =====================================================
    // 1. Configuration de la connexion FastAPI
    // =====================================================

    public EquipmentDocumentRagService(
            @Value("${ai.assistant.url}") String assistantUrl,
            @Value("${ai.assistant.internal-key}") String internalKey
    ) {

        // Utiliser explicitement HTTP/1.1
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);

        // L'indexation peut prendre du temps
        requestFactory.setReadTimeout(Duration.ofMinutes(5));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(assistantUrl)
                .build();

        this.internalKey = internalKey;
    }

    // =====================================================
    // 2. Envoyer un PDF existant vers FastAPI
    // =====================================================

    public IndexJob indexDocument(
            Long documentId,
            Long equipmentId,
            Long usineId,
            String fileName,
            byte[] pdfBytes
    ) {

        // Vérifier la clé interne
        if (internalKey == null || internalKey.isBlank()) {
            throw new IllegalStateException(
                    "AI_INTERNAL_KEY n'est pas configuree."
            );
        }

        // Vérifier les identifiants
        Objects.requireNonNull(
                documentId,
                "documentId requis"
        );

        Objects.requireNonNull(
                equipmentId,
                "equipmentId requis"
        );

        Objects.requireNonNull(
                usineId,
                "usineId requis"
        );

        // Vérifier le contenu PDF
        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new IllegalArgumentException(
                    "Le fichier PDF est vide."
            );
        }

        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException(
                    "Le nom du fichier PDF est manquant."
            );
        }

        // =================================================
        // 3. Préparer le fichier PDF
        // =================================================

        ByteArrayResource pdfResource =
                new ByteArrayResource(pdfBytes) {

                    @Override
                    public String getFilename() {
                        return fileName;
                    }
                };

        HttpHeaders fileHeaders = new HttpHeaders();

        fileHeaders.setContentType(
                MediaType.APPLICATION_PDF
        );

        HttpEntity<ByteArrayResource> filePart =
                new HttpEntity<>(
                        pdfResource,
                        fileHeaders
                );

        // =================================================
        // 4. Construire le formulaire multipart
        // =================================================

        MultiValueMap<String, Object> body =
                new LinkedMultiValueMap<>();

        body.add("file", filePart);

        body.add(
                "document_id",
                documentId.toString()
        );

        body.add(
                "equipment_id",
                equipmentId.toString()
        );

        body.add(
                "usine_id",
                usineId.toString()
        );

        // =================================================
        // 5. Envoyer le PDF vers FastAPI
        // =================================================

        IndexJob job = restClient.post()
                .uri("/rag/index-equipment-document")
                .header(
                        "X-Internal-Key",
                        internalKey
                )
                .contentType(
                        MediaType.MULTIPART_FORM_DATA
                )
                .body(body)
                .retrieve()
                .body(IndexJob.class);
        if (job == null || job.jobId() == null || job.jobId().isBlank() || job.status() == null) {
            throw new IllegalStateException("Reponse d'indexation invalide.");
        }
        return job;
    }
}
