package com.afkathon.psst.controller;

import com.afkathon.psst.dto.BootstrapResponse;
import com.afkathon.psst.dto.ChatImproveRequest;
import com.afkathon.psst.dto.ErrorResponse;
import com.afkathon.psst.dto.EvaluateRequest;
import com.afkathon.psst.dto.EvaluateResponse;
import com.afkathon.psst.dto.ExportDocumentRequest;
import com.afkathon.psst.dto.ImproveResponse;
import com.afkathon.psst.dto.OneClickImproveRequest;
import com.afkathon.psst.dto.PsstGenerateRequest;
import com.afkathon.psst.dto.PsstGenerateResponse;
import com.afkathon.psst.dto.SavedFileInfo;
import com.afkathon.psst.dto.SectionCopyResponse;
import com.afkathon.psst.dto.SlotChatRequest;
import com.afkathon.psst.dto.SlotChatResponse;
import com.afkathon.psst.dto.SlotExtractRequest;
import com.afkathon.psst.dto.SlotExtractResponse;
import com.afkathon.psst.dto.SlotResearchRequest;
import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.CriterionEvaluation;
import com.afkathon.psst.model.ImprovementSuggestion;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.ResearchStatus;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SlotStatus;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PsstEndToEndFlowTest {

    @TempDir
    static Path tempExportDir;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("app.ai.mode", () -> "mock");
        registry.add("app.storage.export-dir", () -> tempExportDir.toAbsolutePath().toString());
        registry.add("app.storage.save-exports-locally", () -> "true");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("FR-001: 무인증 부트스트랩/메타 엔드포인트 및 잘못된 아이디어 입력 차단(400)을 검증한다")
    void fr001BootstrapAndValidation() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.aiMode").value("mock"))
                .andExpect(jsonPath("$.rateLimitEnabled").value(false));

        MvcResult bootstrapRes = mockMvc.perform(get("/api/v1/bootstrap"))
                .andExpect(status().isOk())
                .andReturn();
        BootstrapResponse bootstrap = objectMapper.readValue(
                bootstrapRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                BootstrapResponse.class
        );
        assertThat(bootstrap.authRequired()).isFalse();
        assertThat(bootstrap.serverPersistenceEnabled()).isFalse();
        assertThat(bootstrap.featuredSample()).isNotNull();
        assertThat(bootstrap.sampleIdeas()).isNotEmpty();
        assertThat(bootstrap.slotSchema().allSlots()).hasSize(9);
        assertThat(bootstrap.rubricSchema().allCriteria()).hasSize(8);
        assertThat(bootstrap.inputGuideExamples()).isNotEmpty();

        mockMvc.perform(get("/api/v1/samples"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ideaPrompt").isNotEmpty());

        mockMvc.perform(get("/api/v1/schemas/slots"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.length()").value(4));

        mockMvc.perform(get("/api/v1/schemas/rubric"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_score").value(100));

        // 빈 입력 / 너무 짧은 입력 차단
        MvcResult badRes = mockMvc.perform(post("/api/v1/slots/extract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SlotExtractRequest("카페 앱", "예비창업패키지", null))))
                .andExpect(status().isBadRequest())
                .andReturn();

        ErrorResponse error = objectMapper.readValue(
                badRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                ErrorResponse.class
        );
        assertThat(error.code()).isEqualTo("INVALID_IDEA_INPUT");
        assertThat(error.hints()).isNotEmpty();
    }

    @Test
    @DisplayName("FR-002 ~ FR-007 & NFR-002/005/007: 슬롯 추출 → 채팅 보완 → 웹 조사 → PSST 생성 → 채점 → 원클릭/채팅 개선 → 내보내기 전체 여정")
    void fullEndToEndJourney() throws Exception {
        // 1. FR-001: featured sample 조회
        MvcResult bootstrapResult = mockMvc.perform(get("/api/v1/bootstrap"))
                .andExpect(status().isOk())
                .andReturn();
        BootstrapResponse bootstrap = objectMapper.readValue(
                bootstrapResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
                BootstrapResponse.class
        );
        String idea = bootstrap.featuredSample().ideaPrompt();
        String targetProgram = bootstrap.featuredSample().targetProgram();

        // 2. FR-002: 슬롯 추출 (9개 슬롯 및 FILLED / NEEDS_USER_INPUT / NEEDS_RESEARCH 분류 확인)
        MvcResult extractResult = mockMvc.perform(post("/api/v1/slots/extract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SlotExtractRequest(idea, targetProgram, null))))
                .andExpect(status().isOk())
                .andReturn();
        SlotExtractResponse extractRes = objectMapper.readValue(
                extractResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
                SlotExtractResponse.class
        );
        assertThat(extractRes.slots()).hasSize(9);
        assertThat(extractRes.slots().stream().map(SlotItem::slotId))
                .containsExactly("P-1-1", "P-1-2", "S1-2-1", "S1-2-2", "S2-3-1", "S2-3-2", "S2-3-3", "T-4-1", "T-4-2");
        assertThat(extractRes.slots()).anyMatch(s -> s.status() == SlotStatus.FILLED);
        assertThat(extractRes.slots()).anyMatch(s -> s.status() == SlotStatus.NEEDS_USER_INPUT);
        assertThat(extractRes.slots()).anyMatch(s -> s.status() == SlotStatus.NEEDS_RESEARCH);

        // 3. FR-003 (Chat): 빈칸 슬롯(T-4-1) 채팅 보완 -> FILLED 갱신 및 completionStats 업데이트
        List<SlotItem> currentSlots = new ArrayList<>(extractRes.slots());
        int beforeFilled = extractRes.completionStats().filledCount();

        MvcResult chatResult = mockMvc.perform(post("/api/v1/slots/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SlotChatRequest(
                                idea,
                                currentSlots,
                                List.of(),
                                "단기 지원금 5천만원은 개발비 2,500만원, 실증 마케팅 1,500만원, 인건비 1,000만원으로 집행하고 M1~M3 마일스톤을 달성합니다.",
                                "T-4-1"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        SlotChatResponse chatRes = objectMapper.readValue(
                chatResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
                SlotChatResponse.class
        );
        assertThat(chatRes.touchedSlotIds()).contains("T-4-1");
        assertThat(chatRes.updatedSlots().stream().filter(s -> s.slotId().equals("T-4-1")).findFirst())
                .isPresent()
                .get()
                .satisfies(s -> assertThat(s.status()).isEqualTo(SlotStatus.FILLED));
        assertThat(chatRes.completionStats().filledCount()).isGreaterThanOrEqualTo(beforeFilled);
        currentSlots = new ArrayList<>(chatRes.updatedSlots());

        // 4. FR-003 (Research): mock 모드에서는 가짜 출처를 [출처 확인됨]으로 반환하지 않고 NO_RELIABLE_SOURCE + citations=[] + [사용자 입력 필요] 반환
        MvcResult researchResult = mockMvc.perform(post("/api/v1/slots/research")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SlotResearchRequest(
                                idea, "P-1-2", currentSlots, null
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        SlotResearchResponse researchRes = objectMapper.readValue(
                researchResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
                SlotResearchResponse.class
        );
        assertThat(researchRes.researchStatus()).isEqualTo(ResearchStatus.NO_RELIABLE_SOURCE);
        assertThat(researchRes.badge()).isEqualTo(ConfidenceBadge.USER_INPUT_REQUIRED);
        assertThat(researchRes.badgeLabel()).isEqualTo("[사용자 입력 필요]");
        assertThat(researchRes.citations()).isEmpty();
        assertThat(researchRes.updatedSlot().content()).contains("[사용자 입력 필요]");

        // 존재하지 않는 슬롯 ID -> HTTP 400
        mockMvc.perform(post("/api/v1/slots/research")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SlotResearchRequest(
                                idea, "INVALID-99", currentSlots, null
                        ))))
                .andExpect(status().isBadRequest());

        // P-1-2 갱신 반영 (일부 미입력 슬롯은 intentionally 남겨 FR-004 검증)
        currentSlots = currentSlots.stream()
                .map(s -> s.slotId().equals("P-1-2") ? researchRes.updatedSlot() : s)
                .toList();

        // 5. FR-004: 미입력 슬롯이 남아 있어도 PSST 생성 허용, 4대 섹션·표·불릿·[사용자 입력 필요]·references[] 포함
        MvcResult genResult = mockMvc.perform(post("/api/v1/psst/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstGenerateRequest(
                                extractRes.projectTitle(),
                                targetProgram,
                                idea,
                                currentSlots,
                                List.of()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        PsstGenerateResponse genRes = objectMapper.readValue(
                genResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
                PsstGenerateResponse.class
        );
        PsstDocument docV1 = genRes.document();
        assertThat(docV1.sections())
                .hasSize(4)
                .extracting(PsstSection::sectionCode)
                .containsExactly(SectionCode.P, SectionCode.S1, SectionCode.S2, SectionCode.T);
        assertThat(docV1.sections())
                .allSatisfy(sec -> assertThat(sec.subsections()).isNotEmpty());
        assertThat(docV1.references()).isEmpty();
        assertThat(docV1.fullMarkdown()).contains("[사용자 입력 필요]");
        assertThat(genRes.missingSlotCount()).isGreaterThan(0);

        // 6. FR-005: 100점 추상화 채점표 평가
        MvcResult evalResult = mockMvc.perform(post("/api/v1/evaluation/score")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new EvaluateRequest(docV1, null))))
                .andExpect(status().isOk())
                .andReturn();
        EvaluateResponse evalRes = objectMapper.readValue(
                evalResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
                EvaluateResponse.class
        );
        assertThat(evalRes.evaluation().items()).hasSize(8);
        assertThat(evalRes.evaluation().items().stream().map(CriterionEvaluation::criterionId))
                .containsExactly("E-01", "E-02", "E-03", "E-04", "E-05", "E-06", "E-07", "E-08");
        assertThat(evalRes.evaluation().categorySummaries()).hasSize(4);
        int sumItemScores = evalRes.evaluation().items().stream().mapToInt(CriterionEvaluation::score).sum();
        assertThat(evalRes.evaluation().totalScore()).isEqualTo(sumItemScores);

        List<CriterionEvaluation> deducted = evalRes.evaluation().items().stream()
                .filter(i -> i.deductedScore() > 0)
                .toList();
        assertThat(deducted).isNotEmpty();
        assertThat(deducted).allSatisfy(item -> {
            assertThat(item.deductions()).isNotEmpty();
            assertThat(item.deductions().getFirst().quote()).isNotBlank();
            assertThat(item.suggestions()).isNotEmpty();
        });

        // 7. FR-006 (One-click improve + Before->After + Undo snapshot + 섹션 격리)
        ImprovementSuggestion suggestion = deducted.stream()
                .flatMap(item -> item.suggestions().stream())
                .max(Comparator.comparingInt(ImprovementSuggestion::expectedScoreGain))
                .orElseThrow();
        SectionCode targetSectionCode = suggestion.targetSectionCode();
        Map<SectionCode, PsstSection> beforeByCode = docV1.sections().stream()
                .collect(Collectors.toMap(PsstSection::sectionCode, s -> s));

        MvcResult improveResult = mockMvc.perform(post("/api/v1/psst/improve/one-click")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new OneClickImproveRequest(
                                docV1,
                                suggestion,
                                evalRes.evaluation(),
                                true
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        ImproveResponse improveRes = objectMapper.readValue(
                improveResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
                ImproveResponse.class
        );
        assertThat(improveRes.updatedSectionCode()).isEqualTo(targetSectionCode);
        assertThat(improveRes.previousSection()).isEqualTo(beforeByCode.get(targetSectionCode));
        assertThat(improveRes.updatedDocument().version()).isEqualTo(docV1.version() + 1);

        // 나머지 3개 섹션은 byte-for-byte 동일 유지 확인
        for (PsstSection afterSec : improveRes.updatedDocument().sections()) {
            if (afterSec.sectionCode() != targetSectionCode) {
                assertThat(afterSec).isEqualTo(beforeByCode.get(afterSec.sectionCode()));
            }
        }
        assertThat(improveRes.reEvaluation()).isNotNull();
        assertThat(improveRes.reEvaluation().comparison()).isNotNull();
        assertThat(improveRes.reEvaluation().comparison().afterTotalScore())
                .isGreaterThan(improveRes.reEvaluation().comparison().beforeTotalScore());
        assertThat(improveRes.reEvaluation().comparison().totalDelta()).isGreaterThan(0);

        // 8. FR-006 (Chat improve): 대상 섹션(S1)만 수정, 나머지 3개 섹션 불변
        PsstDocument docV2 = improveRes.updatedDocument();
        Map<SectionCode, PsstSection> beforeV2ByCode = docV2.sections().stream()
                .collect(Collectors.toMap(PsstSection::sectionCode, s -> s));

        MvcResult chatImproveResult = mockMvc.perform(post("/api/v1/psst/improve/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChatImproveRequest(
                                docV2,
                                SectionCode.S1,
                                "실현가능성 섹션에 파일럿 실증 KPI와 데이터 해자(Moat) 근거를 보강해 주세요.",
                                List.of(),
                                improveRes.reEvaluation(),
                                false
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        ImproveResponse chatImproveRes = objectMapper.readValue(
                chatImproveResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
                ImproveResponse.class
        );
        assertThat(chatImproveRes.updatedSectionCode()).isEqualTo(SectionCode.S1);
        for (PsstSection afterSec : chatImproveRes.updatedDocument().sections()) {
            if (afterSec.sectionCode() != SectionCode.S1) {
                assertThat(afterSec).isEqualTo(beforeV2ByCode.get(afterSec.sectionCode()));
            }
        }

        PsstDocument finalDoc = chatImproveRes.updatedDocument();

        // 9. FR-007 & 프로젝트 내부 저장소: DOCX / Markdown / Print HTML / Sections / Files API + Path Traversal 차단
        MvcResult docxResult = mockMvc.perform(post("/api/v1/export/docx")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ExportDocumentRequest(finalDoc, "test-psst-plan"))))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Saved-File-Name"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andReturn();

        byte[] docxBytes = docxResult.getResponse().getContentAsByteArray();
        assertThat(docxBytes.length).isGreaterThan(100);
        assertThat(docxBytes[0]).isEqualTo((byte) 'P');
        assertThat(docxBytes[1]).isEqualTo((byte) 'K');
        String savedDocxName = docxResult.getResponse().getHeader("X-Saved-File-Name");
        String exportAccessToken = docxResult.getResponse().getHeader("X-Export-Access-Token");
        assertThat(savedDocxName).endsWith(".docx");
        assertThat(exportAccessToken).isNotBlank();

        try (XWPFDocument xwpf = new XWPFDocument(new ByteArrayInputStream(docxBytes))) {
            String allText = xwpf.getParagraphs().stream()
                    .map(XWPFParagraph::getText)
                    .collect(Collectors.joining("\n"));
            assertThat(allText).contains("문제인식");
            assertThat(allText).contains("실현가능성");
            assertThat(allText).contains("성장전략");
            assertThat(allText).contains("팀구성");
            assertThat(xwpf.getTables()).isNotEmpty();
        }

        // Markdown
        MvcResult mdResult = mockMvc.perform(post("/api/v1/export/markdown")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ExportDocumentRequest(finalDoc, "test-psst-md"))))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Saved-File-Name"))
                .andExpect(header().exists("X-Export-Access-Token"))
                .andReturn();
        String mdText = mdResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(mdText).contains("문제인식", "실현가능성", "성장전략", "팀구성", "|");

        // Print HTML
        MvcResult htmlResult = mockMvc.perform(post("/api/v1/export/print-html")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ExportDocumentRequest(finalDoc, "test-psst-print"))))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn();
        String htmlText = htmlResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(htmlText).contains("<!DOCTYPE html>", "@media print");

        // Sections clipboard copy
        MvcResult sectionsResult = mockMvc.perform(post("/api/v1/export/sections")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ExportDocumentRequest(finalDoc, null))))
                .andExpect(status().isOk())
                .andReturn();
        SectionCopyResponse sectionCopy = objectMapper.readValue(
                sectionsResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
                SectionCopyResponse.class
        );
        assertThat(sectionCopy.sections()).hasSize(4);
        assertThat(sectionCopy.sections()).allSatisfy(s -> {
            assertThat(s.markdown()).isNotBlank();
            assertThat(s.plainText()).isNotBlank();
        });

        // Export listing disabled by default (Defect D) -> 403 EXPORT_LISTING_DISABLED
        mockMvc.perform(get("/api/v1/export/files"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EXPORT_LISTING_DISABLED"));

        // Download & delete require valid X-Export-Access-Token
        mockMvc.perform(get("/api/v1/export/files/{fileName}", savedDocxName))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/export/files/{fileName}", savedDocxName)
                        .header("X-Export-Access-Token", "invalid-token"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/export/files/{fileName}", savedDocxName)
                        .header("X-Export-Access-Token", exportAccessToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")));

        // Path traversal 방어 검증
        mockMvc.perform(get("/api/v1/export/files/..%2F..%2Fetc%2Fpasswd")
                        .header("X-Export-Access-Token", exportAccessToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FILE_NAME"));

        mockMvc.perform(delete("/api/v1/export/files/{fileName}", savedDocxName))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/export/files/{fileName}", savedDocxName)
                        .header("X-Export-Access-Token", "invalid-token"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/export/files/{fileName}", savedDocxName)
                        .header("X-Export-Access-Token", exportAccessToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/v1/export/files/{fileName}", savedDocxName)
                        .header("X-Export-Access-Token", exportAccessToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("P1 SSE 스트리밍: /slots/extract/stream 및 /psst/generate/stream이 progress, chunk, result 이벤트를 전송한다")
    void p1SseStreamingEndpoints() throws Exception {
        String idea = "동네 카페 점주들의 식자재 폐기를 줄이기 위해 POS 매출과 날씨를 연동해 적정 발주량을 추천하는 AI SaaS";

        // 1. /slots/extract/stream
        MvcResult extractAsync = mockMvc.perform(post("/api/v1/slots/extract/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SlotExtractRequest(idea, "예비창업패키지", null))))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult extractDone = mockMvc.perform(asyncDispatch(extractAsync))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();

        String extractSseBody = extractDone.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(extractSseBody).contains("event:progress");
        assertThat(extractSseBody).contains("event:result");
        assertThat(extractSseBody).contains("\"type\":\"result\"");

        // Extract slots first so we can stream generate
        MvcResult syncExtract = mockMvc.perform(post("/api/v1/slots/extract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SlotExtractRequest(idea, "예비창업패키지", null))))
                .andExpect(status().isOk())
                .andReturn();
        SlotExtractResponse extractRes = objectMapper.readValue(
                syncExtract.getResponse().getContentAsString(StandardCharsets.UTF_8),
                SlotExtractResponse.class
        );

        // 2. /psst/generate/stream
        MvcResult generateAsync = mockMvc.perform(post("/api/v1/psst/generate/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PsstGenerateRequest(
                                extractRes.projectTitle(),
                                "예비창업패키지",
                                idea,
                                extractRes.slots(),
                                List.of()
                        ))))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult generateDone = mockMvc.perform(asyncDispatch(generateAsync))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();

        String generateSseBody = generateDone.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(generateSseBody).contains("event:progress");
        assertThat(generateSseBody).contains("event:chunk");
        assertThat(generateSseBody).contains("SECTION_READY");
        assertThat(generateSseBody).contains("event:result");
    }
}
