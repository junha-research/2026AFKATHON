package com.afkathon.psst.psstapi.service;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.exception.AiProviderException;
import com.afkathon.psst.exception.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * 레포 루트의 팀 Node AI 서버(ai/server.mjs, 기본 http://127.0.0.1:3000)와 통신하는 HTTP 클라이언트.
 * AI_SERVER_URL이 설정되었거나 AI_MODE=ai-server일 때 /api/psst/* 요청을 ai/server.mjs로 직접 중계한다.
 */
@Component
public class AiServerProxyClient {

    private static final Logger log = LoggerFactory.getLogger(AiServerProxyClient.class);

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public AiServerProxyClient(AppProperties appProperties, ObjectMapper objectMapper, RestClient.Builder builder) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;

        AppProperties.Ai ai = appProperties.getAi();
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500, ai.getServerConnectTimeoutMs())))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(Math.max(1000, ai.getServerReadTimeoutMs())));

        String baseUrl = ai.hasServerUrl() ? normalizeBaseUrl(ai.getServerUrl()) : "http://127.0.0.1:3000";
        this.restClient = builder
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }

    public boolean isEnabled() {
        String mode = appProperties.getAi().getMode();
        if ("mock".equalsIgnoreCase(mode) || "gemini".equalsIgnoreCase(mode)) {
            return false;
        }
        if ("ai-server".equalsIgnoreCase(mode)) {
            return true;
        }
        return appProperties.getAi().hasServerUrl();
    }

    public <T> T get(String path, Class<T> responseType) {
        try {
            String raw = restClient.get()
                    .uri(path)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);
            return parseBody(raw, responseType);
        } catch (RestClientResponseException ex) {
            throw translateUpstreamError(path, ex);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("AI server GET {} failed: {}", path, ex.getMessage());
            throw new AiProviderException(
                    "AI_SERVER_UNAVAILABLE",
                    "AI 서버(ai/server.mjs)에 연결하지 못했습니다. 서버 실행 상태를 확인해 주세요.",
                    true,
                    ex
            );
        }
    }

    public <T> T post(String path, Object body, Class<T> responseType) {
        try {
            String raw = restClient.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return parseBody(raw, responseType);
        } catch (RestClientResponseException ex) {
            throw translateUpstreamError(path, ex);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("AI server POST {} failed: {}", path, ex.getMessage());
            throw new AiProviderException(
                    "AI_SERVER_UNAVAILABLE",
                    "AI 서버(ai/server.mjs) 호출 중 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.",
                    true,
                    ex
            );
        }
    }

    private <T> T parseBody(String raw, Class<T> responseType) throws Exception {
        if (raw == null || raw.isBlank()) {
            throw new AiProviderException("AI_SERVER_EMPTY_RESPONSE", "AI 서버 응답이 비어 있습니다.", true);
        }
        return objectMapper.readValue(raw, responseType);
    }

    private ApiException translateUpstreamError(String path, RestClientResponseException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.BAD_GATEWAY;
        }
        String code = "AI_SERVER_HTTP_" + status.value();
        String message = "AI 서버 요청 처리 중 오류가 발생했습니다.";
        boolean retryable = status.is5xxServerError() || status == HttpStatus.TOO_MANY_REQUESTS;

        try {
            String body = ex.getResponseBodyAsString();
            if (body != null && !body.isBlank()) {
                JsonNode root = objectMapper.readTree(body);
                JsonNode err = root.path("error");
                if (err.isObject()) {
                    if (!err.path("code").asText("").isBlank()) code = err.path("code").asText();
                    if (!err.path("message").asText("").isBlank()) message = err.path("message").asText();
                    if (err.has("retryable")) retryable = err.path("retryable").asBoolean(retryable);
                } else if (!root.path("message").asText("").isBlank()) {
                    message = root.path("message").asText();
                }
            }
        } catch (Exception ignored) {
        }

        String retryAfter = ex.getResponseHeaders() != null
                ? ex.getResponseHeaders().getFirst("Retry-After")
                : null;
        List<String> hints = (retryAfter != null && !retryAfter.isBlank())
                ? List.of("Retry-After: " + retryAfter.trim() + "초 후 다시 시도해 주세요.")
                : List.of();

        log.warn("AI server {} returned HTTP {} [{}]", path, status.value(), code);
        return new ApiException(status, code, message, retryable, hints, retryAfter);
    }

    private String normalizeBaseUrl(String raw) {
        String trimmed = raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
