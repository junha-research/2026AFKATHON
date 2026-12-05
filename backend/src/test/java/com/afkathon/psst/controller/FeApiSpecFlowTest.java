package com.afkathon.psst.controller;

import com.afkathon.psst.fe.dto.AnalyzeIdeaRequest;
import com.afkathon.psst.fe.dto.AnalyzeIdeaResponse;
import com.afkathon.psst.fe.dto.ApplyImprovementRequest;
import com.afkathon.psst.fe.dto.ChatSlotRequest;
import com.afkathon.psst.fe.dto.ChatSlotResponse;
import com.afkathon.psst.fe.dto.EditSectionRequest;
import com.afkathon.psst.fe.dto.FeGradingCriterion;
import com.afkathon.psst.fe.dto.FeGradingReport;
import com.afkathon.psst.fe.dto.FeImprovementSuggestion;
import com.afkathon.psst.fe.dto.FePsstDocument;
import com.afkathon.psst.fe.dto.FePsstSectionDoc;
import com.afkathon.psst.fe.dto.FePsstSlot;
import com.afkathon.psst.fe.dto.GeneratePsstRequest;
import com.afkathon.psst.fe.dto.GradePsstRequest;
import com.afkathon.psst.fe.dto.ParsePdfResponse;
import com.afkathon.psst.fe.dto.ResearchSlotRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FeApiSpecFlowTest {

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
    @DisplayName("POST /api/parse-pdf: 유효한 PDF에서 텍스트·페이지 수·요약을 추출하고 비PDF(400)/20MB초과(413)/빈텍스트(400)를 차단한다")
    void parsePdfExtractsAndValidatesFiles() throws Exception {
        byte[] validPdf = createInMemoryPdf("Smart Cafe Inventory AI SaaS reduces food waste by 18% using POS sales and weather forecasting.");
        MockMultipartFile pdfPart = new MockMultipartFile(
                "file",
                "startup-idea.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                validPdf
        );

        MvcResult okRes = mockMvc.perform(multipart("/api/parse-pdf").file(pdfPart))
                .andExpect(status().isOk())
                .andReturn();
        ParsePdfResponse parsed = objectMapper.readValue(
                okRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                ParsePdfResponse.class
        );
        assertThat(parsed.fileName()).isEqualTo("startup-idea.pdf");
        assertThat(parsed.pageCount()).isEqualTo(1);
        assertThat(parsed.extractedText()).contains("Smart Cafe Inventory AI SaaS");
        assertThat(parsed.summaryIdea()).isNotBlank();

        // Non-PDF -> 400
        MockMultipartFile txtPart = new MockMultipartFile(
                "file",
                "notes.txt",
                MediaType.TEXT_PLAIN_VALUE,
                "not a pdf".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/parse-pdf").file(txtPart))
                .andExpect(status().isBadRequest());

        // Oversized (> 20MB) -> 413 PAYLOAD_TOO_LARGE
        byte[] oversized = new byte[20 * 1024 * 1024 + 10];
        System.arraycopy("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII), 0, oversized, 0, 9);
        MockMultipartFile bigPart = new MockMultipartFile(
                "file",
                "huge.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                oversized
        );
        mockMvc.perform(multipart("/api/parse-pdf").file(bigPart))
                .andExpect(status().isPayloadTooLarge());

        // Scanned / blank text PDF in mock mode -> 400 PDF_TEXT_UNREADABLE
        byte[] emptyTextPdf = createInMemoryPdf("");
        MockMultipartFile scannedPart = new MockMultipartFile(
                "file",
                "scanned.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                emptyTextPdf
        );
        mockMvc.perform(multipart("/api/parse-pdf").file(scannedPart))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("BE_API_SPEC 8개 엔드포인트 전체 통합 플로우: analyze -> research -> chat -> generate -> grade -> apply-improvement -> re-grade -> edit-section")
    void fullFeApiSpecEndToEndFlow() throws Exception {
        // 1) POST /api/analyze-idea: invalid short idea -> 400
        mockMvc.perform(post("/api/analyze-idea")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AnalyzeIdeaRequest("짧음"))))
                .andExpect(status().isBadRequest());

        // 2) POST /api/analyze-idea: valid idea -> 200
        String idea = "동네 소형 카페 사장님들이 감으로 발주하다 식자재를 폐기하는 문제를 해결하기 위해, POS 매출과 날씨를 연동해 적정 발주량을 추천하고 공동발주를 연결하는 AI SaaS입니다.";
        MvcResult analyzeRes = mockMvc.perform(post("/api/analyze-idea")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AnalyzeIdeaRequest(idea))))
                .andExpect(status().isOk())
                .andReturn();
        String analyzeRaw = analyzeRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode analyzeJson = objectMapper.readTree(analyzeRaw);
        assertThat(analyzeJson.has("firstActiveSlotId")).isTrue();

        AnalyzeIdeaResponse analyzed = objectMapper.readValue(analyzeRaw, AnalyzeIdeaResponse.class);
        assertThat(analyzed.projectTitle()).isNotBlank();
        assertThat(analyzed.slots()).hasSize(9);
        assertThat(analyzed.slots()).extracting(FePsstSlot::status)
                .contains("filled", "needs_research", "needs_question");
        assertThat(analyzed.initialMessages()).isNotEmpty();
        assertThat(analyzed.firstActiveSlotId()).isNotBlank();

        // 3) POST /api/research-slot: mock 모드에서는 가짜 출처를 반환하지 않고 needs_user_input + 사용자 입력 필요 + sources=[] 반환
        FePsstSlot marketSlot = analyzed.slots().stream()
                .filter(s -> "P-1-2".equals(s.id()))
                .findFirst()
                .orElseThrow();
        MvcResult researchRes = mockMvc.perform(post("/api/research-slot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ResearchSlotRequest(marketSlot, idea))))
                .andExpect(status().isOk())
                .andReturn();
        FePsstSlot researchedSlot = objectMapper.readValue(
                researchRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                FePsstSlot.class
        );
        assertThat(researchedSlot.status()).isEqualTo("needs_user_input");
        assertThat(researchedSlot.reliability()).isEqualTo("사용자 입력 필요");
        assertThat(researchedSlot.sources()).isEmpty();

        // 3b) POST /api/research-slot: legacy FE slot ID (p-market) also returns needs_user_input in mock mode
        FePsstSlot legacySlot = new FePsstSlot(
                "p-market", "P", "목표 시장 규모 (TAM·SAM·SOM)", "시장 규모와 통계 출처",
                "", "needs_research", null, "국내 외식업 소상공인 시장 규모 통계", List.of(), null, null
        );
        MvcResult legacyResearchRes = mockMvc.perform(post("/api/research-slot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ResearchSlotRequest(legacySlot, idea))))
                .andExpect(status().isOk())
                .andReturn();
        FePsstSlot researchedLegacy = objectMapper.readValue(
                legacyResearchRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                FePsstSlot.class
        );
        assertThat(researchedLegacy.id()).isEqualTo("p-market");
        assertThat(researchedLegacy.status()).isEqualTo("needs_user_input");
        assertThat(researchedLegacy.reliability()).isEqualTo("사용자 입력 필요");
        assertThat(researchedLegacy.sources()).isEmpty();

        // Merge researched P-1-2 into slots list
        List<FePsstSlot> currentSlots = analyzed.slots().stream()
                .map(s -> "P-1-2".equals(s.id()) ? researchedSlot : s)
                .toList();

        // 4) POST /api/chat-slot
        String activeId = analyzed.firstActiveSlotId();
        MvcResult chatRes = mockMvc.perform(post("/api/chat-slot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChatSlotRequest(
                                "핵심 기능 프로토타입을 구축했고 파일럿 카페 5곳에서 폐기율 15% 감소 테스트를 완료했습니다.",
                                activeId,
                                currentSlots
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String chatRaw = chatRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode chatJson = objectMapper.readTree(chatRaw);
        assertThat(chatJson.has("nextActiveSlotId")).isTrue();
        assertThat(chatJson.has("targetSlot")).isTrue();

        ChatSlotResponse chatResp = objectMapper.readValue(chatRaw, ChatSlotResponse.class);
        assertThat(chatResp.targetSlot()).isNotNull();
        assertThat(chatResp.targetSlot().id()).isEqualTo(activeId);
        assertThat(chatResp.targetSlot().status()).isEqualTo("filled");
        assertThat(chatResp.targetSlot().value()).contains("파일럿 카페 5곳");
        assertThat(chatResp.assistantMessage()).isNotNull();
        assertThat(chatResp.assistantMessage().role()).isEqualTo("assistant");
        assertThat(chatResp.updatedSlots()).hasSize(9);

        // 5) POST /api/generate-psst (even with remaining unfilled slots -> FR-004 [사용자 입력 필요])
        MvcResult genRes = mockMvc.perform(post("/api/generate-psst")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GeneratePsstRequest(
                                analyzed.projectTitle(),
                                idea,
                                chatResp.updatedSlots()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        FePsstDocument generatedDoc = objectMapper.readValue(
                genRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                FePsstDocument.class
        );
        assertThat(generatedDoc.sections().keySet()).containsExactly("P", "S1", "S2", "T");
        assertThat(generatedDoc.references()).isEmpty();
        generatedDoc.sections().values().forEach(sec -> {
            assertThat(sec.table()).isNotNull();
            assertThat(sec.table().headers()).isNotEmpty();
            assertThat(sec.table().rows()).isNotEmpty();
        });
        // Unfilled slots must show [사용자 입력 필요]
        String allGeneratedText = objectMapper.writeValueAsString(generatedDoc);
        assertThat(allGeneratedText).contains("[사용자 입력 필요]");

        // 6) POST /api/grade-psst (before improvement)
        MvcResult gradeBeforeRes = mockMvc.perform(post("/api/grade-psst")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GradePsstRequest(generatedDoc, List.of()))))
                .andExpect(status().isOk())
                .andReturn();
        FeGradingReport beforeReport = objectMapper.readValue(
                gradeBeforeRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                FeGradingReport.class
        );
        assertThat(beforeReport.maxTotalScore()).isEqualTo(100);
        assertThat(beforeReport.criteria()).hasSize(8);
        assertThat(beforeReport.criteria()).extracting(FeGradingCriterion::id)
                .containsExactly("E-01", "E-02", "E-03", "E-04", "E-05", "E-06", "E-07", "E-08");
        int sumBefore = beforeReport.criteria().stream().mapToInt(FeGradingCriterion::score).sum();
        assertThat(beforeReport.totalScore()).isEqualTo(sumBefore);
        assertThat(beforeReport.criteria()).allSatisfy(c -> {
            assertThat(c.deductionReason()).isNotBlank();
            assertThat(c.quotedEvidence()).isNotBlank();
            assertThat(c.suggestions()).isNotEmpty();
            c.suggestions().forEach(s -> assertThat(s.proposedBullets()).isNotEmpty());
        });

        // Pick a suggestion targeting an unfilled or improvable section (e.g., S2 or T or first criterion with suggestion)
        FeImprovementSuggestion chosenSuggestion = beforeReport.criteria().stream()
                .filter(c -> !c.suggestions().isEmpty())
                .filter(c -> "S2".equals(c.category()) || "T".equals(c.category()))
                .findFirst()
                .orElse(beforeReport.criteria().getFirst())
                .suggestions().getFirst();
        String targetSectionKey = chosenSuggestion.targetSection();

        // Regression guard (Defect B): passing appliedSuggestionIds on the exact same document must NOT inflate score (+0)
        MvcResult sameDocAppliedRes = mockMvc.perform(post("/api/grade-psst")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GradePsstRequest(
                                generatedDoc,
                                List.of(chosenSuggestion.id())
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        FeGradingReport sameDocAppliedReport = objectMapper.readValue(
                sameDocAppliedRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                FeGradingReport.class
        );
        assertThat(sameDocAppliedReport.totalScore()).isEqualTo(beforeReport.totalScore());

        // 7) POST /api/apply-improvement -> modifies ONLY targetSection
        MvcResult applyRes = mockMvc.perform(post("/api/apply-improvement")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ApplyImprovementRequest(generatedDoc, chosenSuggestion))))
                .andExpect(status().isOk())
                .andReturn();
        FePsstDocument improvedDoc = objectMapper.readValue(
                applyRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                FePsstDocument.class
        );
        assertThat(improvedDoc.sections().keySet()).containsExactly("P", "S1", "S2", "T");
        for (String key : List.of("P", "S1", "S2", "T")) {
            FePsstSectionDoc beforeSec = generatedDoc.sections().get(key);
            FePsstSectionDoc afterSec = improvedDoc.sections().get(key);
            if (key.equals(targetSectionKey)) {
                assertThat(afterSec).isNotEqualTo(beforeSec);
                assertThat(afterSec.bullets()).containsAll(chosenSuggestion.proposedBullets());
            } else {
                assertThat(afterSec).isEqualTo(beforeSec);
            }
        }

        // Re-grade after improvement -> score must increase and suggestion must show applied=true
        MvcResult gradeAfterRes = mockMvc.perform(post("/api/grade-psst")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new GradePsstRequest(
                                improvedDoc,
                                List.of(chosenSuggestion.id())
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        FeGradingReport afterReport = objectMapper.readValue(
                gradeAfterRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                FeGradingReport.class
        );
        assertThat(afterReport.totalScore()).isGreaterThan(beforeReport.totalScore());
        FeGradingCriterion targetCritAfter = afterReport.criteria().stream()
                .filter(c -> c.id().equals(chosenSuggestion.criterionId()))
                .findFirst()
                .orElseThrow();
        assertThat(targetCritAfter.suggestions().getFirst().applied()).isTrue();

        // 8) POST /api/edit-section -> modifies ONLY S2, leaves P/S1/T byte-for-byte equal
        String instruction = "B2B 월 구독 단가를 4.9만 원으로 보강하고 초기 제휴 채널을 추가해줘";
        MvcResult editRes = mockMvc.perform(post("/api/edit-section")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new EditSectionRequest(
                                improvedDoc, "S2", instruction
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        FePsstDocument editedDoc = objectMapper.readValue(
                editRes.getResponse().getContentAsString(StandardCharsets.UTF_8),
                FePsstDocument.class
        );
        assertThat(editedDoc.sections().get("P")).isEqualTo(improvedDoc.sections().get("P"));
        assertThat(editedDoc.sections().get("S1")).isEqualTo(improvedDoc.sections().get("S1"));
        assertThat(editedDoc.sections().get("T")).isEqualTo(improvedDoc.sections().get("T"));
        assertThat(editedDoc.sections().get("S2").bullets())
                .anyMatch(b -> b.contains("사용자 수정 요청 반영(근거 확인 전)") && b.contains("4.9만 원"));
    }

    private byte[] createInMemoryPdf(String text) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            if (text != null && !text.isBlank()) {
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.newLineAtOffset(50, 700);
                    cs.showText(text);
                    cs.endText();
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
