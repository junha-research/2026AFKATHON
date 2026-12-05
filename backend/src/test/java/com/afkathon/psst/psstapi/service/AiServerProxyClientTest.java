package com.afkathon.psst.psstapi.service;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.exception.ApiException;
import com.afkathon.psst.fe.dto.AnalyzeIdeaRequest;
import com.afkathon.psst.fe.dto.AnalyzeIdeaResponse;
import com.afkathon.psst.fe.dto.FePsstSlot;
import com.afkathon.psst.fe.dto.ResearchSlotRequest;
import com.afkathon.psst.fe.service.FeCopilotService;
import com.afkathon.psst.psstapi.dto.ApiBlock;
import com.afkathon.psst.psstapi.dto.ApiDocument;
import com.afkathon.psst.psstapi.dto.ApiDraftSource;
import com.afkathon.psst.psstapi.dto.ApiEvidence;
import com.afkathon.psst.psstapi.dto.ApiGrade;
import com.afkathon.psst.psstapi.dto.ApiPart;
import com.afkathon.psst.psstapi.dto.ApiSection;
import com.afkathon.psst.psstapi.dto.ApiSlot;
import com.afkathon.psst.psstapi.dto.ApiSlotValue;
import com.afkathon.psst.psstapi.dto.PsstAnalyzeRequest;
import com.afkathon.psst.psstapi.dto.PsstConfigResponse;
import com.afkathon.psst.psstapi.dto.PsstDraftResponse;
import com.afkathon.psst.psstapi.dto.PsstGradeRequest;
import com.afkathon.psst.psstapi.dto.PsstGradeResponse;
import com.afkathon.psst.psstapi.dto.PsstResearchRequest;
import com.afkathon.psst.psstapi.dto.PsstResearchResponse;
import com.afkathon.psst.psstapi.dto.PsstReviseRequest;
import com.afkathon.psst.psstapi.dto.PsstReviseResponse;
import com.afkathon.psst.schema.SchemaRegistry;
import com.afkathon.psst.service.EvaluationService;
import com.afkathon.psst.service.HallucinationGuardService;
import com.afkathon.psst.service.SlotWorkflowService;
import com.afkathon.psst.service.ai.AiEngineRouter;
import com.afkathon.psst.service.ai.GeminiApiClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AiServerProxyClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AppProperties appProperties;
    private AiServerProxyClient proxyClient;
    private MockRestServiceServer mockServer;
    private SchemaRegistry schemaRegistry;

    @BeforeEach
    void setUp() throws Exception {
        appProperties = new AppProperties();
        appProperties.getAi().setMode("ai-server");
        appProperties.getAi().setServerUrl("http://127.0.0.1:3000");

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();

        proxyClient = new AiServerProxyClient(appProperties, objectMapper, RestClient.builder());
        // Replace internal RestClient with the MockRestServiceServer-backed RestClient
        RestClient mockedRestClient = builder.baseUrl("http://127.0.0.1:3000").build();
        Field rcField = AiServerProxyClient.class.getDeclaredField("restClient");
        rcField.setAccessible(true);
        rcField.set(proxyClient, mockedRestClient);

        schemaRegistry = new SchemaRegistry(objectMapper, appProperties);
        schemaRegistry.loadSchemas();
    }

    @Test
    @DisplayName("isEnabled()는 AI_MODE=ai-server 또는 AI_SERVER_URL 설정 시 true, mock/gemini 명시 시 false를 반환한다")
    void checksEnabledModes() {
        assertThat(proxyClient.isEnabled()).isTrue();

        appProperties.getAi().setMode("auto");
        appProperties.getAi().setServerUrl("http://127.0.0.1:3000");
        assertThat(proxyClient.isEnabled()).isTrue();

        appProperties.getAi().setServerUrl("");
        assertThat(proxyClient.isEnabled()).isFalse();

        appProperties.getAi().setMode("mock");
        appProperties.getAi().setServerUrl("http://127.0.0.1:3000");
        assertThat(proxyClient.isEnabled()).isFalse();
    }

    @Test
    @DisplayName("ai/server.mjs의 /api/psst/{config,analyze,research,draft,grade,revise} 프록시 호출 및 POST Content-Type=application/json 보장")
    void proxiesAllSixPsstStagesToAiServer() throws Exception {
        PsstConfigResponse configRes = new PsstConfigResponse(
                new PsstConfigResponse.SlotsConfig("v1-1-0", List.of()),
                "v1-0-0",
                true
        );
        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/config"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(objectMapper.writeValueAsString(configRes), MediaType.APPLICATION_JSON));

        ApiDraftSource analyzeRes = new ApiDraftSource(
                "v1-1-0",
                List.of(new ApiSlot("P-1-1", new ApiSlotValue.Idea("동네 카페 발주 문제"), null)),
                List.of()
        );
        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/analyze"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess(objectMapper.writeValueAsString(analyzeRes), MediaType.APPLICATION_JSON));

        String evId = UUID.randomUUID().toString();
        ApiEvidence ev = new ApiEvidence(evId, "P-1-2", "국내 외식업 사업체 수 통계 인용문입니다.", "https://kosis.kr/stat", "KOSIS", "A".repeat(43));
        PsstResearchResponse researchRes = PsstResearchResponse.found("P-1-2", List.of(ev));
        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/research"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess(objectMapper.writeValueAsString(researchRes), MediaType.APPLICATION_JSON));

        String rev1 = UUID.randomUUID().toString();
        ApiSection sec = new ApiSection("problem", List.of(new ApiBlock("paragraph", List.of(new ApiPart("text", "문제 정의")))));
        ApiDocument doc = new ApiDocument("v1-1-0", analyzeRes.slots(), List.of(ev), rev1, List.of(sec, sec, sec, sec));
        PsstDraftResponse draftRes = new PsstDraftResponse(doc);
        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/draft"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess(objectMapper.writeValueAsString(draftRes), MediaType.APPLICATION_JSON));

        PsstGradeResponse gradeRes = new PsstGradeResponse(new ApiGrade(rev1, "v1-0-0", "openrouter:test", 80, 100, List.of()));

        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/grade"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess(objectMapper.writeValueAsString(gradeRes), MediaType.APPLICATION_JSON));

        String rev2 = UUID.randomUUID().toString();
        PsstReviseResponse reviseRes = new PsstReviseResponse(rev1, rev2, sec);
        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/revise"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess(objectMapper.writeValueAsString(reviseRes), MediaType.APPLICATION_JSON));

        PsstApiService psstApiService = new PsstApiService(
                schemaRegistry,
                mock(SlotWorkflowService.class),
                new HallucinationGuardService(),
                mock(EvaluationService.class),
                mock(AiEngineRouter.class),
                mock(GeminiApiClient.class),
                appProperties,
                mock(EvidenceProofService.class),
                proxyClient
        );

        assertThat(psstApiService.getConfig().aiConfigured()).isTrue();
        assertThat(psstApiService.analyze(new PsstAnalyzeRequest("동네 카페 AI 발주 SaaS")).slots()).hasSize(1);
        assertThat(psstApiService.research(new PsstResearchRequest("P-1-2", "시장 규모")).status()).isEqualTo("found");
        assertThat(psstApiService.draft(analyzeRes).document().revision()).isEqualTo(rev1);
        assertThat(psstApiService.grade(new PsstGradeRequest(doc)).grade().total()).isEqualTo(80);
        assertThat(psstApiService.revise(new PsstReviseRequest(doc, "problem", "보강")).revision()).isEqualTo(rev2);
        mockServer.verify();
    }

    @Test
    @DisplayName("업스트림 409 / 429 (Retry-After 포함) / 502 오류를 ApiException으로 정확히 변환한다")
    void translatesUpstreamErrorsIncludingRetryAfter() {
        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/draft"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"slots_changed\",\"message\":\"슬롯 정의가 변경되었습니다.\",\"retryable\":false}}"));

        assertThatThrownBy(() -> proxyClient.post("/api/psst/draft", new ApiDraftSource("v0", List.of(), List.of()), PsstDraftResponse.class))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("slots_changed");
                    assertThat(apiEx.isRetryable()).isFalse();
                });

        mockServer.verify();
        mockServer.reset();

        org.springframework.http.HttpHeaders headers429 = new org.springframework.http.HttpHeaders();
        headers429.add("Retry-After", "42");
        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/analyze"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .headers(headers429)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"rate_limit\",\"message\":\"요청 한도에 도달했습니다.\",\"retryable\":true}}"));

        assertThatThrownBy(() -> proxyClient.post("/api/psst/analyze", new PsstAnalyzeRequest("동네 카페 AI 발주 SaaS"), ApiDraftSource.class))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(apiEx.getCode()).isEqualTo("rate_limit");
                    assertThat(apiEx.isRetryable()).isTrue();
                    assertThat(apiEx.getRetryAfter()).isEqualTo("42");
                });

        mockServer.verify();
        mockServer.reset();

        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/grade"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"invalid_ai_output\",\"message\":\"AI 응답 오류\",\"retryable\":true}}"));

        assertThatThrownBy(() -> proxyClient.post("/api/psst/grade", "{}", PsstGradeResponse.class))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(apiEx.getCode()).isEqualTo("invalid_ai_output");
                    assertThat(apiEx.isRetryable()).isTrue();
                });

        mockServer.verify();
    }

    @Test
    @DisplayName("FeCopilotService는 aiServerProxyClient.isEnabled()일 때 analyzeIdea 및 researchSlot을 ai/server.mjs로 라우팅해 FePsstSlot으로 변환한다")
    void routesFeCopilotAnalyzeAndResearchToAiServer() throws Exception {
        ApiDraftSource analyzeRes = new ApiDraftSource(
                "v1-1-0",
                List.of(
                        new ApiSlot("P-1-1", new ApiSlotValue.Idea("동네 카페 식자재 폐기 문제"), null),
                        new ApiSlot("P-1-2", null, null),
                        new ApiSlot("S1-2-1", null, "현재 MVP 개발 진행 상황을 알려주세요.")
                ),
                List.of()
        );
        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/analyze"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(objectMapper.writeValueAsString(analyzeRes), MediaType.APPLICATION_JSON));

        String evId = UUID.randomUUID().toString();
        ApiEvidence ev = new ApiEvidence(evId, "P-1-2", "국내 카페 시장 규모 통계 인용문입니다.", "https://kosis.kr/stat", "통계청 KOSIS", "A".repeat(43));
        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/research"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(objectMapper.writeValueAsString(PsstResearchResponse.found("P-1-2", List.of(ev))), MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("http://127.0.0.1:3000/api/psst/research"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(objectMapper.writeValueAsString(PsstResearchResponse.needsInput("S2-3-3", "[사용자 입력 필요]", "no_evidence", true)), MediaType.APPLICATION_JSON));

        FeCopilotService feService = new FeCopilotService(
                schemaRegistry,
                mock(SlotWorkflowService.class),
                new HallucinationGuardService(),
                mock(EvaluationService.class),
                mock(AiEngineRouter.class),
                mock(GeminiApiClient.class),
                appProperties,
                Executors.newSingleThreadExecutor(),
                proxyClient
        );

        AnalyzeIdeaResponse analyzed = feService.analyzeIdea(new AnalyzeIdeaRequest("동네 카페 식자재 폐기 절감 AI SaaS"));
        assertThat(analyzed.slots()).hasSize(3);
        assertThat(analyzed.slots().get(0).status()).isEqualTo("filled");
        assertThat(analyzed.slots().get(1).status()).isEqualTo("needs_research");
        assertThat(analyzed.slots().get(2).status()).isEqualTo("needs_question");

        FePsstSlot marketSlot = analyzed.slots().get(1);
        FePsstSlot foundRes = feService.researchSlot(new ResearchSlotRequest(marketSlot, "동네 카페 식자재 폐기 절감 AI SaaS"));
        assertThat(foundRes.status()).isEqualTo("filled");
        assertThat(foundRes.reliability()).isEqualTo("출처 확인됨");
        assertThat(foundRes.sources()).hasSize(1);
        assertThat(foundRes.sources().getFirst().url()).isEqualTo("https://kosis.kr/stat");

        FePsstSlot fundSlot = new FePsstSlot("S2-3-3", "S2", "자금 조달", "자금 조달 계획", "", "needs_research", null, "초기창업패키지 자금", List.of(), null, null);
        FePsstSlot missingRes = feService.researchSlot(new ResearchSlotRequest(fundSlot, "동네 카페 식자재 폐기 절감 AI SaaS"));
        assertThat(missingRes.status()).isEqualTo("needs_user_input");
        assertThat(missingRes.reliability()).isEqualTo("사용자 입력 필요");
        assertThat(missingRes.sources()).isEmpty();

        mockServer.verify();
    }
}
