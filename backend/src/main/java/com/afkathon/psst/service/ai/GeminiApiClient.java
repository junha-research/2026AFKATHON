package com.afkathon.psst.service.ai;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.exception.AiProviderException;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.service.HallucinationGuardService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Google Gemini REST API (v1beta) 클라이언트.
 * - API 키는 URL 쿼리가 아닌 x-goog-api-key 헤더로만 전달 (NFR-005 로그 유출 방지)
 * - Structured JSON 출력 모드 + Google Search Grounding(tools: google_search) 모두 지원
 */
@Component
public class GeminiApiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiApiClient.class);

    private final RestClient geminiRestClient;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final HallucinationGuardService hallucinationGuardService;

    public GeminiApiClient(
            RestClient geminiRestClient,
            AppProperties appProperties,
            ObjectMapper objectMapper,
            HallucinationGuardService hallucinationGuardService
    ) {
        this.geminiRestClient = geminiRestClient;
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.hallucinationGuardService = hallucinationGuardService;
    }

    public JsonNode generateJson(String model, String systemInstruction, String userPrompt, double temperature) {
        Map<String, Object> body = buildBasePayload(systemInstruction, userPrompt, temperature, true, false);
        JsonNode response = executeWithRetry(model, body);
        String text = extractCandidateText(response);
        return parseJsonText(text);
    }

    public JsonNode generateJsonWithPdf(
            String model,
            String systemInstruction,
            String userPrompt,
            byte[] pdfBytes,
            double temperature
    ) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new IllegalArgumentException("pdfBytes must not be empty");
        }
        String base64Pdf = Base64.getEncoder().encodeToString(pdfBytes);
        List<Map<String, Object>> parts = List.of(
                Map.of("inline_data", Map.of(
                        "mime_type", "application/pdf",
                        "data", base64Pdf
                )),
                Map.of("text", userPrompt)
        );
        Map<String, Object> body = buildPayloadWithParts(systemInstruction, parts, temperature, true, false);
        JsonNode response = executeWithRetry(model, body);
        String text = extractCandidateText(response);
        return parseJsonText(text);
    }

    public GroundedResponse generateWithGoogleSearch(String model, String systemInstruction, String userPrompt, double temperature) {
        // Google Search Grounding 사용 시 responseMimeType=application/json 과 호환 제약이 있을 수 있어
        // 텍스트 JSON 출력 지시 + groundingMetadata 추출 방식으로 안전하게 파싱한다.
        Map<String, Object> body = buildBasePayload(systemInstruction, userPrompt, temperature, false, true);
        JsonNode response = executeWithRetry(model, body);
        String text = extractCandidateText(response);
        List<SourceCitation> citations = extractGroundingCitations(response);
        List<String> searchQueries = extractWebSearchQueries(response);
        JsonNode parsedJson = tryParseJsonText(text);
        return new GroundedResponse(text, parsedJson, citations, searchQueries);
    }

    private Map<String, Object> buildBasePayload(
            String systemInstruction,
            String userPrompt,
            double temperature,
            boolean jsonMimeType,
            boolean enableGoogleSearch
    ) {
        return buildPayloadWithParts(
                systemInstruction,
                List.of(Map.of("text", userPrompt)),
                temperature,
                jsonMimeType,
                enableGoogleSearch
        );
    }

    private Map<String, Object> buildPayloadWithParts(
            String systemInstruction,
            List<Map<String, Object>> userParts,
            double temperature,
            boolean jsonMimeType,
            boolean enableGoogleSearch
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();

        if (systemInstruction != null && !systemInstruction.isBlank()) {
            payload.put("system_instruction", Map.of(
                    "parts", List.of(Map.of("text", systemInstruction))
            ));
        }

        payload.put("contents", List.of(Map.of(
                "role", "user",
                "parts", userParts
        )));

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", temperature);
        if (jsonMimeType) {
            generationConfig.put("responseMimeType", "application/json");
        }
        payload.put("generationConfig", generationConfig);

        if (enableGoogleSearch) {
            payload.put("tools", List.of(Map.of("google_search", Map.of())));
        }

        return payload;
    }

    private JsonNode executeWithRetry(String model, Map<String, Object> payload) {
        AppProperties.Gemini cfg = appProperties.getAi().getGemini();
        if (!cfg.hasApiKey()) {
            throw new AiProviderException(
                    "GEMINI_API_KEY_MISSING",
                    "서버에 GEMINI_API_KEY 환경변수가 설정되지 않았습니다.",
                    false
            );
        }

        String effectiveModel = (model == null || model.isBlank()) ? cfg.getModel() : model;
        int maxAttempts = Math.max(1, cfg.getMaxRetries() + 1);
        Exception lastError = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                String rawBody = geminiRestClient.post()
                        .uri("/v1beta/models/{model}:generateContent", effectiveModel)
                        .header("x-goog-api-key", cfg.getApiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(payload)
                        .retrieve()
                        .body(String.class);

                if (rawBody == null || rawBody.isBlank()) {
                    throw new AiProviderException("GEMINI_EMPTY_RESPONSE", "AI 응답이 비어 있습니다.", true);
                }
                return objectMapper.readTree(rawBody);
            } catch (RestClientResponseException ex) {
                lastError = ex;
                int status = ex.getStatusCode().value();
                log.warn("Gemini API HTTP error (status={}, attempt={}/{})", status, attempt, maxAttempts);
                boolean retryable = status == 429 || status >= 500;
                if (!retryable || attempt == maxAttempts) {
                    String msg = status == 429
                            ? "AI 모델 호출 한도에 일시적으로 도달했습니다. 잠시 후 다시 시도해 주세요."
                            : "AI 모델 응답 처리 중 오류가 발생했습니다. 해당 단계만 다시 시도해 주세요.";
                    throw new AiProviderException("GEMINI_HTTP_" + status, msg, retryable, ex);
                }
                sleepQuietly(600L * attempt);
            } catch (AiProviderException ex) {
                throw ex;
            } catch (Exception ex) {
                lastError = ex;
                log.warn("Gemini API call failed (attempt={}/{}): {}", attempt, maxAttempts, ex.getMessage());
                if (attempt == maxAttempts) {
                    throw new AiProviderException(
                            "GEMINI_TIMEOUT_OR_NETWORK",
                            "AI 응답 시간이 초과되었거나 네트워크 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.",
                            true,
                            lastError
                    );
                }
                sleepQuietly(600L * attempt);
            }
        }

        throw new AiProviderException("GEMINI_UNKNOWN_ERROR", "AI 호출에 실패했습니다.", true, lastError);
    }

    private String extractCandidateText(JsonNode root) {
        JsonNode candidates = root.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            throw new AiProviderException("GEMINI_NO_CANDIDATE", "AI가 유효한 결과를 생성하지 못했습니다. 다시 시도해 주세요.", true);
        }
        JsonNode parts = candidates.get(0).path("content").path("parts");
        StringBuilder sb = new StringBuilder();
        if (parts.isArray()) {
            for (JsonNode part : parts) {
                String t = part.path("text").asText("");
                if (!t.isEmpty()) {
                    if (!sb.isEmpty()) sb.append("\n");
                    sb.append(t);
                }
            }
        }
        if (sb.isEmpty()) {
            throw new AiProviderException("GEMINI_EMPTY_TEXT", "AI 생성 본문이 비어 있습니다. 다시 시도해 주세요.", true);
        }
        return sb.toString();
    }

    private List<SourceCitation> extractGroundingCitations(JsonNode root) {
        List<SourceCitation> raw = new ArrayList<>();
        JsonNode candidates = root.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            return List.of();
        }
        JsonNode metadata = candidates.get(0).path("groundingMetadata");
        JsonNode chunks = metadata.path("groundingChunks");
        int idx = 1;
        if (chunks.isArray()) {
            for (JsonNode chunk : chunks) {
                JsonNode web = chunk.path("web");
                String uri = web.path("uri").asText("");
                String title = web.path("title").asText("");
                if (!uri.isBlank()) {
                    raw.add(SourceCitation.of(
                            "ref-" + idx++,
                            title.isBlank() ? hallucinationGuardService.extractDomain(uri) : title,
                            uri,
                            hallucinationGuardService.extractDomain(uri),
                            null,
                            ConfidenceBadge.VERIFIED_SOURCE
                    ));
                }
            }
        }
        return hallucinationGuardService.sanitizeAndDeduplicateCitations(raw);
    }

    private List<String> extractWebSearchQueries(JsonNode root) {
        List<String> queries = new ArrayList<>();
        JsonNode candidates = root.path("candidates");
        if (candidates.isArray() && !candidates.isEmpty()) {
            JsonNode qNode = candidates.get(0).path("groundingMetadata").path("webSearchQueries");
            if (qNode.isArray()) {
                for (JsonNode q : qNode) {
                    if (!q.asText("").isBlank()) {
                        queries.add(q.asText());
                    }
                }
            }
        }
        return queries;
    }

    JsonNode parseJsonText(String rawText) {
        JsonNode parsed = tryParseJsonText(rawText);
        if (parsed == null) {
            throw new AiProviderException(
                    "GEMINI_INVALID_JSON",
                    "AI 응답 형식을 해석하지 못했습니다. 해당 단계를 다시 시도해 주세요.",
                    true
            );
        }
        return parsed;
    }

    JsonNode tryParseJsonText(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return null;
        }
        String cleaned = stripCodeFences(rawText.trim());
        try {
            return objectMapper.readTree(cleaned);
        } catch (Exception firstError) {
            // JSON 블록({ ... })만 추출 재시도
            int start = cleaned.indexOf('{');
            int end = cleaned.lastIndexOf('}');
            if (start >= 0 && end > start) {
                try {
                    return objectMapper.readTree(cleaned.substring(start, end + 1));
                } catch (Exception ignored) {
                    return null;
                }
            }
            return null;
        }
    }

    private String stripCodeFences(String text) {
        String s = text;
        if (s.startsWith("```json")) {
            s = s.substring(7);
        } else if (s.startsWith("```")) {
            s = s.substring(3);
        }
        if (s.endsWith("```")) {
            s = s.substring(0, s.length() - 3);
        }
        return s.trim();
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public record GroundedResponse(
            String text,
            JsonNode json,
            List<SourceCitation> citations,
            List<String> searchQueries
    ) {}
}
