
package com.gmao.gmao_backend.equipment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

@Service
public class EquipmentDiagnosticAiService {

    private final RestClient restClient;
    private final String internalKey;

    public EquipmentDiagnosticAiService(
            @Value("${ai.assistant.url}") String assistantUrl,
            @Value("${ai.assistant.internal-key}") String internalKey
    ) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);

        // Ollama peut prendre plusieurs minutes sur CPU.
        requestFactory.setReadTimeout(Duration.ofMinutes(6));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(assistantUrl)
                .build();

        this.internalKey = internalKey;
    }

    public Map<String, Object> diagnostiquer(
            String question,
            Long usineId,
            Long equipmentId,
            String equipmentCode
    ) {
        if (internalKey == null || internalKey.isBlank()) {
            throw new IllegalStateException(
                    "AI_INTERNAL_KEY n'est pas configuree."
            );
        }

        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException(
                    "La question est obligatoire."
            );
        }

        if (usineId == null || equipmentId == null ||
                equipmentCode == null || equipmentCode.isBlank()) {
            throw new IllegalArgumentException(
                    "Les informations de l'equipement sont incompletes."
            );
        }

        Map<String, Object> requestBody = Map.of(
                "question", question,
                "usine_id", usineId,
                "equipment_id", equipmentId,
                "equipment_code", equipmentCode
        );

        return restClient.post()
                .uri("/chat/diagnostic")
                .header("X-Internal-Key", internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .body(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() {});
    }

public Map<String, Object> discuter(String question) {
    if (internalKey == null || internalKey.isBlank()) {
        throw new IllegalStateException(
            "AI_INTERNAL_KEY n'est pas configuree."
        );
    }

    if (question == null || question.isBlank()) {
        throw new IllegalArgumentException(
            "La question est obligatoire."
        );
    }

    String questionNettoyee = question.trim();

    if (questionNettoyee.length() > 2000) {
        throw new IllegalArgumentException(
            "La question ne doit pas depasser 2000 caracteres."
        );
    }

    return restClient.post()
            .uri("/chat")
            .header("X-Internal-Key", internalKey)
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("question", questionNettoyee))
            .retrieve()
            .body(
                new org.springframework.core.ParameterizedTypeReference<
                    Map<String, Object>
                >() {}
            );
}

}
