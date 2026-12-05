package com.afkathon.psst.controller;

import com.afkathon.psst.psstapi.dto.ApiBlock;
import com.afkathon.psst.psstapi.dto.ApiDocument;
import com.afkathon.psst.psstapi.dto.ApiDraftSource;
import com.afkathon.psst.psstapi.dto.ApiEvidence;
import com.afkathon.psst.psstapi.dto.ApiGrade;
import com.afkathon.psst.psstapi.dto.ApiGradeCriterion;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PsstApiContractTest {

    @TempDir
    static Path tempExportDir;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("app.ai.mode", () -> "mock");
        registry.add("app.storage.export-dir", () -> tempExportDir.toAbsolutePath().toString());
        registry.add("app.storage.save-exports-locally", () -> "false");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("라이브 FE /api/psst/* 전체 계약 플로우: config -> analyze -> research -> draft -> grade -> revise -> re-grade 점수 상승 + 보안/오류 계약")
    void fullLiveFeContractFlowAndSecurityGuards() throws Exception {
        // 1. GET /api/psst/config
        MvcResult configRes = mockMvc.perform(get("/api/psst/config"))
                .andExpect(status().isOk())
                .andReturn();
        String configRaw = configRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode configJson = objectMapper.readTree(configRaw);
        assertThat(configJson.path("aiConfigured").asBoolean()).isFalse();
        assertThat(configJson.path("rubricVersion").asText()).isEqualTo("v1-0-0");
        assertThat(configJson.path("slots").path("version").asText()).isEqualTo("v1-1-0");

        // Non-researchable slots MUST serialize explicit "research": null
        for (JsonNode slotNode : configJson.path("slots").path("slots")) {
            assertThat(slotNode.has("research")).isTrue();
            if ("S1-2-1".equals(slotNode.path("id").asText())) {
                assertThat(slotNode.path("research").isNull()).isTrue();
            }
        }

        PsstConfigResponse config = objectMapper.readValue(configRaw, PsstConfigResponse.class);
        assertThat(config.slots().slots()).hasSize(9);
        assertThat(config.slots().slots()).extracting(PsstConfigResponse.ConfigSlot::sectionId)
                .containsOnly("problem", "solution", "scaleUp", "team");
        Map<String, PsstConfigResponse.ConfigSlot> configById = config.slots().slots().stream()
                .collect(Collectors.toMap(PsstConfigResponse.ConfigSlot::id, s -> s));

        // 2. POST /api/psst/analyze (invalid short idea -> 400 with dual error format)
        MvcResult shortErrRes = mockMvc.perform(post("/api/psst/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstAnalyzeRequest("짧은입력"))))
                .andExpect(status().isBadRequest())
                .andReturn();
        JsonNode shortErrJson = objectMapper.readTree(shortErrRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(shortErrJson.path("message").asText()).isNotBlank();
        assertThat(shortErrJson.path("error").path("message").asText()).isEqualTo(shortErrJson.path("message").asText());
        assertThat(shortErrJson.path("error").path("retryable").asBoolean()).isFalse();

        // 2b. POST /api/psst/analyze (10-char meaningful idea -> 200, synced with UI minimum)
        mockMvc.perform(post("/api/psst/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstAnalyzeRequest("동네 카페 AI 발주 SaaS"))))
                .andExpect(status().isOk());

        // 2c. POST /api/psst/analyze (full valid idea)
        String idea = "동네 소형 카페·음식점 사장님들이 매일 감으로 식자재를 발주하다가 재고가 남아 폐기하는 문제를 해결하기 위해 POS 매출과 날씨를 연동해 적정 발주량을 추천하는 SaaS 플랫폼입니다.";
        MvcResult analyzeRes = mockMvc.perform(post("/api/psst/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstAnalyzeRequest(idea))))
                .andExpect(status().isOk())
                .andReturn();
        String analyzeRaw = analyzeRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode analyzeJson = objectMapper.readTree(analyzeRaw);
        assertThat(analyzeJson.path("slotsVersion").asText()).isEqualTo(config.slots().version());
        for (JsonNode sNode : analyzeJson.path("slots")) {
            assertThat(sNode.has("value")).isTrue();
            assertThat(sNode.has("question")).isTrue();
        }

        ApiDraftSource analyzed = objectMapper.readValue(analyzeRaw, ApiDraftSource.class);
        assertThat(analyzed.slots()).hasSize(9);
        assertThat(analyzed.evidence()).isEmpty();
        for (ApiSlot slot : analyzed.slots()) {
            PsstConfigResponse.ConfigSlot def = configById.get(slot.id());
            if (slot.value() != null) {
                assertThat(slot.value()).isInstanceOf(ApiSlotValue.Idea.class);
                assertThat(slot.question()).isNull();
            } else if (def.research() != null) {
                assertThat(slot.question()).isNull();
            } else {
                assertThat(slot.question()).isNotBlank();
            }
        }

        // 3. POST /api/psst/research (unknown slotId / blank topic / non-researchable -> 400; mock mode P-1-2 -> needs_input)
        mockMvc.perform(post("/api/psst/research")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstResearchRequest("INVALID-SLOT", "외식업 통계"))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/psst/research")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstResearchRequest("P-1-2", "   "))))
                .andExpect(status().isBadRequest());

        MvcResult nonResearchableRes = mockMvc.perform(post("/api/psst/research")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstResearchRequest("S1-2-1", "제품 준비 현황"))))
                .andExpect(status().isBadRequest())
                .andReturn();
        JsonNode nonResearchableJson = objectMapper.readTree(nonResearchableRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(nonResearchableJson.path("code").asText()).isEqualTo("SLOT_NOT_RESEARCHABLE");

        MvcResult researchRes = mockMvc.perform(post("/api/psst/research")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstResearchRequest("P-1-2", "국내 소형 카페 외식업 식자재 시장 규모 통계"))))
                .andExpect(status().isOk())
                .andReturn();
        PsstResearchResponse research = objectMapper.readValue(
                researchRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                PsstResearchResponse.class
        );
        assertThat(research.status()).isEqualTo("needs_input");
        assertThat(research.slotId()).isEqualTo("P-1-2");
        assertThat(research.reason()).isEqualTo("search_not_configured");
        assertThat(research.evidence()).isEmpty();

        // Fill S1-2-1 with user answer, leave T-4-2 null to verify missingSlotId deduction
        List<ApiSlot> draftSlots = analyzed.slots().stream()
                .map(slot -> {
                    if ("S1-2-1".equals(slot.id())) {
                        return new ApiSlot("S1-2-1", new ApiSlotValue.Answer("프로토타입을 개발해 카페 5곳에서 파일럿 검증을 진행 중입니다."), null);
                    }
                    return slot;
                })
                .toList();

        ApiDraftSource validDraftSource = new ApiDraftSource(config.slots().version(), draftSlots, List.of());

        // 4. POST /api/psst/draft guards (409 slots_changed, 400 forged proof)
        ApiDraftSource mismatchedVersion = new ApiDraftSource("v0-0-0", draftSlots, List.of());
        MvcResult conflictRes = mockMvc.perform(post("/api/psst/draft")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mismatchedVersion)))
                .andExpect(status().isConflict())
                .andReturn();
        JsonNode conflictJson = objectMapper.readTree(conflictRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(conflictJson.path("code").asText()).isEqualTo("slots_changed");
        assertThat(conflictJson.path("error").path("code").asText()).isEqualTo("slots_changed");

        ApiEvidence forgedEvidence = new ApiEvidence(
                UUID.randomUUID().toString(),
                "P-1-2",
                "조작된 시장 규모 999조원 수치",
                "https://example.com/fake",
                "조작된 출처",
                "B".repeat(43)
        );
        ApiDraftSource forgedDraftSource = new ApiDraftSource(config.slots().version(), draftSlots, List.of(forgedEvidence));
        mockMvc.perform(post("/api/psst/draft")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(forgedDraftSource)))
                .andExpect(status().isBadRequest());

        // 4b. POST /api/psst/draft (valid)
        MvcResult draftRes = mockMvc.perform(post("/api/psst/draft")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validDraftSource)))
                .andExpect(status().isOk())
                .andReturn();
        PsstDraftResponse draftResp = objectMapper.readValue(
                draftRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                PsstDraftResponse.class
        );
        ApiDocument document = draftResp.document();
        assertThat(UUID.fromString(document.revision())).isNotNull();
        assertThat(document.slotsVersion()).isEqualTo(config.slots().version());
        assertThat(document.sections()).extracting(ApiSection::id)
                .containsExactly("problem", "solution", "scaleUp", "team");

        Set<String> validSlotIds = configById.keySet();
        Set<String> validEvidenceIds = research.evidence().stream().map(ApiEvidence::id).collect(Collectors.toSet());
        for (ApiSection sec : document.sections()) {
            assertThat(sec.blocks()).isNotEmpty();
            for (ApiBlock block : sec.blocks()) {
                assertThat(block.style()).isIn("paragraph", "bullet");
                for (ApiPart part : block.parts()) {
                    if ("slot".equals(part.kind())) {
                        assertThat(validSlotIds).contains(part.value());
                    } else if ("evidence".equals(part.kind())) {
                        assertThat(validEvidenceIds).contains(part.value());
                    }
                }
            }
        }

        // 5. POST /api/psst/grade (before revise)
        MvcResult gradeBeforeRes = mockMvc.perform(post("/api/psst/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstGradeRequest(document))))
                .andExpect(status().isOk())
                .andReturn();
        String gradeBeforeRaw = gradeBeforeRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode gradeBeforeJson = objectMapper.readTree(gradeBeforeRaw);
        for (JsonNode cNode : gradeBeforeJson.path("grade").path("criteria")) {
            assertThat(cNode.has("deduction")).isTrue();
            if (!cNode.path("deduction").isNull()) {
                assertThat(cNode.path("deduction").has("quote")).isTrue();
                assertThat(cNode.path("deduction").has("missingSlotId")).isTrue();
            }
        }

        PsstGradeResponse gradeBeforeResp = objectMapper.readValue(gradeBeforeRaw, PsstGradeResponse.class);
        ApiGrade beforeGrade = gradeBeforeResp.grade();
        assertThat(beforeGrade.revision()).isEqualTo(document.revision());
        assertThat(beforeGrade.rubricVersion()).isEqualTo("v1-0-0");
        assertThat(beforeGrade.scorer()).startsWith("mock:");
        assertThat(beforeGrade.maxTotal()).isEqualTo(100);
        assertThat(beforeGrade.criteria()).hasSize(8);
        assertThat(beforeGrade.total()).isEqualTo(
                beforeGrade.criteria().stream().mapToInt(ApiGradeCriterion::points).sum()
        );

        Set<String> nullSlots = document.slots().stream()
                .filter(s -> s.value() == null)
                .map(ApiSlot::id)
                .collect(Collectors.toSet());

        for (ApiGradeCriterion c : beforeGrade.criteria()) {
            if (c.points() == c.maxPoints()) {
                assertThat(c.deduction()).isNull();
            } else {
                assertThat(c.deduction()).isNotNull();
                assertThat(c.deduction().sectionId()).isIn("problem", "solution", "scaleUp", "team");
                assertThat(c.deduction().reason()).isNotBlank();
                assertThat(c.deduction().suggestion()).isNotBlank();
                boolean hasQuote = c.deduction().quote() != null && !c.deduction().quote().isBlank();
                boolean hasMissingSlot = c.deduction().missingSlotId() != null;
                assertThat(hasQuote ^ hasMissingSlot).isTrue();
                if (hasMissingSlot) {
                    assertThat(nullSlots).contains(c.deduction().missingSlotId());
                }
            }
        }

        // Tampered evidence proof on /grade -> 400
        ApiDocument tamperedDoc = new ApiDocument(
                document.slotsVersion(),
                document.slots(),
                List.of(forgedEvidence),
                document.revision(),
                document.sections()
        );
        mockMvc.perform(post("/api/psst/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstGradeRequest(tamperedDoc))))
                .andExpect(status().isBadRequest());

        // 6. POST /api/psst/revise with unverified numbers in instruction -> sanitized -> grade passes 200
        ApiGradeCriterion firstDeduction = beforeGrade.criteria().stream()
                .filter(c -> c.deduction() != null)
                .findFirst()
                .orElseThrow();
        String targetSectionId = firstDeduction.deduction().sectionId();

        MvcResult reviseRes = mockMvc.perform(post("/api/psst/revise")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstReviseRequest(
                                document,
                                targetSectionId,
                                "매출 5조원, 고객 300곳 확보로 수정해줘"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        PsstReviseResponse reviseResp = objectMapper.readValue(
                reviseRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                PsstReviseResponse.class
        );
        assertThat(reviseResp.baseRevision()).isEqualTo(document.revision());
        assertThat(UUID.fromString(reviseResp.revision())).isNotNull();
        assertThat(reviseResp.revision()).isNotEqualTo(document.revision());
        assertThat(reviseResp.section().id()).isEqualTo(targetSectionId);
        for (ApiBlock block : reviseResp.section().blocks()) {
            for (ApiPart part : block.parts()) {
                if ("text".equals(part.kind())) {
                    assertThat(part.value()).doesNotContain("5조원").doesNotContain("300");
                }
            }
        }

        List<ApiSection> updatedSections = document.sections().stream()
                .map(sec -> sec.id().equals(targetSectionId) ? reviseResp.section() : sec)
                .toList();
        ApiDocument revisedDocument = new ApiDocument(
                document.slotsVersion(),
                document.slots(),
                document.evidence(),
                reviseResp.revision(),
                updatedSections
        );

        mockMvc.perform(post("/api/psst/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstGradeRequest(revisedDocument))))
                .andExpect(status().isOk());

        // 7. Grade guards: unverified numbers ("5조원", "고객 300곳", "①") & blocks/parts > 12 -> 400
        for (String badText : List.of("시장 규모 5조원 달성", "고객 300곳 확보", "핵심 목표 ① 달성")) {
            List<ApiSection> badSections = document.sections().stream()
                    .map(sec -> sec.id().equals("problem")
                            ? new ApiSection("problem", List.of(new ApiBlock("paragraph", List.of(new ApiPart("text", badText)))))
                            : sec)
                    .toList();
            ApiDocument badNumDoc = new ApiDocument(document.slotsVersion(), document.slots(), document.evidence(), document.revision(), badSections);
            mockMvc.perform(post("/api/psst/grade")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new PsstGradeRequest(badNumDoc))))
                    .andExpect(status().isBadRequest());
        }

        List<ApiBlock> tooManyBlocks = new ArrayList<>();
        for (int i = 0; i < 13; i++) {
            tooManyBlocks.add(new ApiBlock("bullet", List.of(new ApiPart("text", "항목"))));
        }
        ApiDocument tooManyBlocksDoc = new ApiDocument(
                document.slotsVersion(), document.slots(), document.evidence(), document.revision(),
                document.sections().stream().map(sec -> sec.id().equals("problem") ? new ApiSection("problem", tooManyBlocks) : sec).toList()
        );
        mockMvc.perform(post("/api/psst/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstGradeRequest(tooManyBlocksDoc))))
                .andExpect(status().isBadRequest());

        List<ApiPart> tooManyParts = new ArrayList<>();
        for (int i = 0; i < 13; i++) {
            tooManyParts.add(new ApiPart("text", "텍스트"));
        }
        ApiDocument tooManyPartsDoc = new ApiDocument(
                document.slotsVersion(), document.slots(), document.evidence(), document.revision(),
                document.sections().stream().map(sec -> sec.id().equals("problem")
                        ? new ApiSection("problem", List.of(new ApiBlock("paragraph", tooManyParts)))
                        : sec).toList()
        );
        mockMvc.perform(post("/api/psst/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstGradeRequest(tooManyPartsDoc))))
                .andExpect(status().isBadRequest());

        // 8. Regression guard (Defect B): adding "[보완 반영]" dummy string must NOT inflate score (+0)
        List<ApiSection> dummyTaggedSections = document.sections().stream()
                .map(sec -> {
                    if (!sec.id().equals("problem")) return sec;
                    List<ApiBlock> nextBlocks = new ArrayList<>(sec.blocks());
                    nextBlocks.add(new ApiBlock("bullet", List.of(new ApiPart("text", "[보완 반영]"))));
                    return new ApiSection("problem", nextBlocks);
                })
                .toList();
        ApiDocument dummyTaggedDoc = new ApiDocument(document.slotsVersion(), document.slots(), document.evidence(), document.revision(), dummyTaggedSections);
        PsstGradeResponse dummyGradeResp = objectMapper.readValue(
                mockMvc.perform(post("/api/psst/grade")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new PsstGradeRequest(dummyTaggedDoc))))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),
                PsstGradeResponse.class
        );
        assertThat(dummyGradeResp.grade().total()).isEqualTo(beforeGrade.total());

        // 9. Filling missing slots and re-drafting/re-grading legitimately increases score
        List<ApiSlot> filledSlots = document.slots().stream()
                .map(slot -> slot.value() == null
                        ? new ApiSlot(slot.id(), new ApiSlotValue.Answer("실제 사용자 입력으로 산출 근거, KPI, 단위 경제성, 실행 로드맵 및 진입장벽을 구체화한 검증 내용입니다. 1차년도 50개소 확보 목표."), null)
                        : slot)
                .toList();
        PsstDraftResponse redraftResp = objectMapper.readValue(
                mockMvc.perform(post("/api/psst/draft")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new ApiDraftSource(config.slots().version(), filledSlots, List.of()))))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),
                PsstDraftResponse.class
        );
        PsstGradeResponse filledGradeResp = objectMapper.readValue(
                mockMvc.perform(post("/api/psst/grade")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new PsstGradeRequest(redraftResp.document()))))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),
                PsstGradeResponse.class
        );
        assertThat(filledGradeResp.grade().total()).isGreaterThan(beforeGrade.total());
    }

    @Test
    @DisplayName("Rate Limit 제거 검증: 연속 15회 버스트 요청에도 백엔드 자체 429를 반환하지 않고 모두 200으로 통과한다")
    void allowsBurstRequestsWithoutBackendRateLimit() throws Exception {
        String analyzeBody = objectMapper.writeValueAsString(
                new PsstAnalyzeRequest("동네 카페 점주들의 식자재 폐기를 줄이기 위해 POS 매출과 날씨를 연동하는 AI SaaS")
        );

        for (int i = 0; i < 15; i++) {
            mockMvc.perform(post("/api/psst/analyze")
                            .header("X-Client-Session-Id", "burst-session")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(analyzeBody))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("Vercel FE CORS 검증: 공식 배포/프리뷰 오리진은 허용하고 미허용 오리진은 거부한다")
    void supportsVercelCorsPreflightAndExposedHeaders() throws Exception {
        for (String allowedOrigin : List.of(
                "https://fe-one-dusky.vercel.app",
                "https://psst-demo-preview.vercel.app"
        )) {
            mockMvc.perform(options("/api/psst/analyze")
                            .header("Origin", allowedOrigin)
                            .header("Access-Control-Request-Method", "POST")
                            .header("Access-Control-Request-Headers", "content-type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", allowedOrigin));

            mockMvc.perform(get("/api/psst/config")
                            .header("Origin", allowedOrigin))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", allowedOrigin))
                    .andExpect(header().string("Access-Control-Expose-Headers", org.hamcrest.Matchers.allOf(
                            org.hamcrest.Matchers.containsString("Content-Disposition"),
                            org.hamcrest.Matchers.containsString("Retry-After"),
                            org.hamcrest.Matchers.containsString("X-Request-Id"),
                            org.hamcrest.Matchers.containsString("X-Saved-File-Name"),
                            org.hamcrest.Matchers.containsString("X-Export-Access-Token")
                    )));
        }

        String disallowedOrigin = "https://evil.example.com";
        mockMvc.perform(options("/api/psst/analyze")
                        .header("Origin", disallowedOrigin)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));

        mockMvc.perform(get("/api/psst/config")
                        .header("Origin", disallowedOrigin))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }
}
