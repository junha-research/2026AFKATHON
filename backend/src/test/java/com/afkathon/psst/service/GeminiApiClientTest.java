package com.afkathon.psst.service;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.exception.AiProviderException;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.service.ai.GeminiApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiApiClientTest {

    private AppProperties appProperties;
    private ObjectMapper objectMapper;
    private MockRestServiceServer mockServer;
    private GeminiApiClient geminiApiClient;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        appProperties.getAi().getGemini().setApiKey("test-gemini-secret-key");
        appProperties.getAi().getGemini().setBaseUrl("https://generativelanguage.googleapis.com");
        appProperties.getAi().getGemini().setMaxRetries(0);

        objectMapper = new ObjectMapper();
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(appProperties.getAi().getGemini().getBaseUrl());
        mockServer = MockRestServiceServer.bindTo(builder).build();

        geminiApiClient = new GeminiApiClient(
                builder.build(),
                appProperties,
                objectMapper,
                new HallucinationGuardService()
        );
    }

    @Test
    @DisplayName("generateJson: x-goog-api-key 헤더만 전송하고(URL 쿼리 제외) responseMimeType 및 코드펜스 JSON을 파싱한다")
    void generateJsonSendsHeaderAndParsesCodeFencedJson() throws Exception {
        String innerJson = "{\"projectTitle\":\"스마트 발주 AI\",\"score\":88}";
        String apiResponse = objectMapper.writeValueAsString(Map.of(
                "candidates", List.of(Map.of(
                        "content", Map.of(
                                "parts", List.of(Map.of("text", "```json\n" + innerJson + "\n```"))
                        )
                ))
        ));

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"))
                .andExpect(requestTo(not(containsString("key="))))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-gemini-secret-key"))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.temperature").value(0.4))
                .andRespond(withSuccess(apiResponse, MediaType.APPLICATION_JSON));

        JsonNode result = geminiApiClient.generateJson(
                "gemini-2.5-flash",
                "한국어 PSST 전문가입니다.",
                "슬롯을 추출하세요.",
                0.4
        );

        mockServer.verify();
        assertThat(result.path("projectTitle").asText()).isEqualTo("스마트 발주 AI");
        assertThat(result.path("score").asInt()).isEqualTo(88);
    }

    @Test
    @DisplayName("generateWithGoogleSearch: google_search 도구를 전송하고 groundingChunks를 SourceCitation 목록으로 파싱한다")
    void generateWithGoogleSearchParsesGroundingChunksAndJson() throws Exception {
        String innerJson = "{\"summary\":\"국내 카페 시장은 연평균 성장 중입니다.\",\"findings\":[]}";
        String apiResponse = objectMapper.writeValueAsString(Map.of(
                "candidates", List.of(Map.of(
                        "content", Map.of(
                                "parts", List.of(Map.of("text", "```json\n" + innerJson + "\n```"))
                        ),
                        "groundingMetadata", Map.of(
                                "webSearchQueries", List.of("국내 카페 시장 규모 통계"),
                                "groundingChunks", List.of(
                                        Map.of("web", Map.of(
                                                "uri", "https://kostat.go.kr/cafe-report",
                                                "title", "통계청 외식업 동향"
                                        )),
                                        Map.of("web", Map.of(
                                                "uri", "https://www.mss.go.kr/policy/123",
                                                "title", "중기부 소상공인 통계"
                                        ))
                                )
                        )
                ))
        ));

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-gemini-secret-key"))
                .andExpect(jsonPath("$.tools[0].google_search").exists())
                .andRespond(withSuccess(apiResponse, MediaType.APPLICATION_JSON));

        GeminiApiClient.GroundedResponse grounded = geminiApiClient.generateWithGoogleSearch(
                "gemini-2.5-flash",
                "시장 조사 전문가입니다.",
                "국내 카페 시장 규모를 조사하세요.",
                0.2
        );

        mockServer.verify();
        assertThat(grounded.json()).isNotNull();
        assertThat(grounded.json().path("summary").asText()).isEqualTo("국내 카페 시장은 연평균 성장 중입니다.");
        assertThat(grounded.searchQueries()).containsExactly("국내 카페 시장 규모 통계");
        assertThat(grounded.citations())
                .hasSize(2)
                .extracting(SourceCitation::url)
                .containsExactly("https://kostat.go.kr/cafe-report", "https://www.mss.go.kr/policy/123");
        assertThat(grounded.citations())
                .allSatisfy(c -> assertThat(c.badge()).isEqualTo(ConfidenceBadge.VERIFIED_SOURCE));
    }

    @Test
    @DisplayName("generateJsonWithPdf: inline_data(application/pdf + Base64)와 JSON 응답 포맷을 전송하고 파싱한다")
    void generateJsonWithPdfSendsInlinePdfAndParsesJson() throws Exception {
        byte[] pdfBytes = "%PDF-1.4 sample".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        String expectedB64 = java.util.Base64.getEncoder().encodeToString(pdfBytes);
        String innerJson = "{\"extractedText\":\"카페 발주 AI\",\"summaryIdea\":\"소상공인 카페 재고 발주 AI SaaS\"}";
        String apiResponse = objectMapper.writeValueAsString(Map.of(
                "candidates", List.of(Map.of(
                        "content", Map.of(
                                "parts", List.of(Map.of("text", innerJson))
                        )
                ))
        ));

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-gemini-secret-key"))
                .andExpect(jsonPath("$.contents[0].parts[0].inline_data.mime_type").value("application/pdf"))
                .andExpect(jsonPath("$.contents[0].parts[0].inline_data.data").value(expectedB64))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andRespond(withSuccess(apiResponse, MediaType.APPLICATION_JSON));

        JsonNode result = geminiApiClient.generateJsonWithPdf(
                "gemini-2.5-flash",
                "PDF 분석 전문가",
                "아이디어를 추출하세요",
                pdfBytes,
                0.2
        );

        mockServer.verify();
        assertThat(result.path("extractedText").asText()).isEqualTo("카페 발주 AI");
        assertThat(result.path("summaryIdea").asText()).contains("재고 발주 AI SaaS");
    }

    @Test
    @DisplayName("GEMINI_API_KEY가 비어 있으면 GEMINI_API_KEY_MISSING(retryable=false) 예외를 발생시킨다")
    void throwsAiProviderExceptionWhenApiKeyMissing() {
        appProperties.getAi().getGemini().setApiKey("");

        assertThatThrownBy(() -> geminiApiClient.generateJson("gemini-2.5-flash", "sys", "prompt", 0.4))
                .isInstanceOf(AiProviderException.class)
                .satisfies(ex -> {
                    AiProviderException apiEx = (AiProviderException) ex;
                    assertThat(apiEx.getCode()).isEqualTo("GEMINI_API_KEY_MISSING");
                    assertThat(apiEx.isRetryable()).isFalse();
                });
    }
}
