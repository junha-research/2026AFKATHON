package com.afkathon.psst.fe.controller;

import com.afkathon.psst.fe.dto.AnalyzeIdeaRequest;
import com.afkathon.psst.fe.dto.AnalyzeIdeaResponse;
import com.afkathon.psst.fe.dto.ApplyImprovementRequest;
import com.afkathon.psst.fe.dto.ChatSlotRequest;
import com.afkathon.psst.fe.dto.ChatSlotResponse;
import com.afkathon.psst.fe.dto.EditSectionRequest;
import com.afkathon.psst.fe.dto.FeGradingReport;
import com.afkathon.psst.fe.dto.FePsstDocument;
import com.afkathon.psst.fe.dto.FePsstSlot;
import com.afkathon.psst.fe.dto.GeneratePsstRequest;
import com.afkathon.psst.fe.dto.GradePsstRequest;
import com.afkathon.psst.fe.dto.ParsePdfResponse;
import com.afkathon.psst.fe.dto.ResearchSlotRequest;
import com.afkathon.psst.fe.service.FeCopilotService;
import com.afkathon.psst.fe.service.PdfParseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
@Tag(name = "0. FE Integration API (BE_API_SPEC)")
public class FeCopilotController {

    private final PdfParseService pdfParseService;
    private final FeCopilotService feCopilotService;

    public FeCopilotController(PdfParseService pdfParseService, FeCopilotService feCopilotService) {
        this.pdfParseService = pdfParseService;
        this.feCopilotService = feCopilotService;
    }

    @PostMapping(value = "/parse-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "1단계: PDF 업로드 및 아이디어 텍스트 추출", description = "BE_API_SPEC 4.1: .pdf 파일에서 텍스트·페이지 수·요약 아이디어를 인메모리로 추출합니다.")
    public ParsePdfResponse parsePdf(@RequestPart("file") MultipartFile file) {
        return pdfParseService.parsePdf(file);
    }

    @PostMapping("/analyze-idea")
    @Operation(summary = "1→2단계: 아이디어 분석 및 PSST 슬롯 추출", description = "BE_API_SPEC 4.2: 아이디어 원문을 분석해 과제명, PSST 슬롯 목록, 초기 채팅 메시지, 첫 질문 슬롯 ID를 반환합니다.")
    public AnalyzeIdeaResponse analyzeIdea(@RequestBody AnalyzeIdeaRequest request) {
        return feCopilotService.analyzeIdea(request);
    }

    @PostMapping("/research-slot")
    @Operation(summary = "2단계: 특정 슬롯 실시간 웹 조사", description = "BE_API_SPEC 4.3: Search Grounding으로 슬롯 근거와 출처를 조사하고 신뢰도 배지를 반환합니다.")
    public FePsstSlot researchSlot(@RequestBody ResearchSlotRequest request) {
        return feCopilotService.researchSlot(request);
    }

    @PostMapping("/chat-slot")
    @Operation(summary = "2단계: 채팅 답변 기반 빈칸 슬롯 반영", description = "BE_API_SPEC 4.4: 사용자 답변을 대상 슬롯에 반영하고 다음 질문 슬롯을 안내합니다.")
    public ChatSlotResponse chatSlot(@RequestBody ChatSlotRequest request) {
        return feCopilotService.chatSlot(request);
    }

    @PostMapping("/generate-psst")
    @Operation(summary = "2→3단계: PSST 표준 양식 사업계획서 초안 생성", description = "BE_API_SPEC 4.5: 미입력 슬롯을 차단하지 않고 [사용자 입력 필요]로 표기해 P·S1·S2·T 문서를 생성합니다.")
    public FePsstDocument generatePsst(@RequestBody GeneratePsstRequest request) {
        return feCopilotService.generatePsst(request);
    }

    @PostMapping("/grade-psst")
    @Operation(summary = "3단계: 강원창경 추상화 채점표 평가 및 개선 제안", description = "BE_API_SPEC 4.6: 100점 채점표(E-01~E-08) 기준으로 점수, 원문 인용 감점 근거, 개선 제안 카드를 생성합니다.")
    public FeGradingReport gradePsst(@RequestBody GradePsstRequest request) {
        return feCopilotService.gradePsst(request);
    }

    @PostMapping("/apply-improvement")
    @Operation(summary = "3단계: 개선 제안 카드 원클릭 반영", description = "BE_API_SPEC 4.7: suggestion.targetSection 만 수정하고 나머지 3개 섹션은 그대로 보존해 반환합니다.")
    public FePsstDocument applyImprovement(@RequestBody ApplyImprovementRequest request) {
        return feCopilotService.applyImprovement(request);
    }

    @PostMapping("/edit-section")
    @Operation(summary = "3단계: 채팅 기반 특정 섹션 수정", description = "BE_API_SPEC 4.8: targetSection 만 수정 지시에 맞춰 보완하고 나머지 3개 섹션은 그대로 보존해 반환합니다.")
    public FePsstDocument editSection(@RequestBody EditSectionRequest request) {
        return feCopilotService.editSection(request);
    }
}
