package com.afkathon.psst.controller;

import com.afkathon.psst.dto.ChatImproveRequest;
import com.afkathon.psst.dto.ImproveResponse;
import com.afkathon.psst.dto.OneClickImproveRequest;
import com.afkathon.psst.dto.PsstGenerateRequest;
import com.afkathon.psst.dto.PsstGenerateResponse;
import com.afkathon.psst.dto.StreamEvent;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.service.PsstDocumentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

@RestController
@RequestMapping("/api/v1/psst")
@Tag(name = "3. PSST Document & Improve")
public class PsstController {

    private final PsstDocumentService psstDocumentService;
    private final ExecutorService aiTaskExecutor;

    public PsstController(
            PsstDocumentService psstDocumentService,
            @Qualifier("aiTaskExecutor") ExecutorService aiTaskExecutor
    ) {
        this.psstDocumentService = psstDocumentService;
        this.aiTaskExecutor = aiTaskExecutor;
    }

    @PostMapping("/generate")
    @Operation(summary = "PSST 사업계획서 초안 생성", description = "FR-004: 보완된 슬롯 데이터를 바탕으로 문제인식(P)·실현가능성(S1)·성장전략(S2)·팀구성(T) 구조의 PSST 문서를 생성합니다.")
    public PsstGenerateResponse generateDocument(@Valid @RequestBody PsstGenerateRequest request) {
        return psstDocumentService.generateDocument(request);
    }

    @PostMapping(value = "/generate/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "PSST 사업계획서 초안 생성 (SSE 섹션별 스트리밍)", description = "P·S1·S2·T 각 섹션이 완성되는 즉시 SECTION_READY chunk 이벤트를 전송하고 최종 문서를 result로 반환합니다.")
    public SseEmitter generateDocumentStream(@Valid @RequestBody PsstGenerateRequest request) {
        return SseStreamHelper.execute(aiTaskExecutor, session -> {
            session.send(StreamEvent.progress("PREPARING_DOCUMENT", 15, "PSST 사업계획서 목차와 핵심 요약 표를 구성하고 있습니다."));
            AtomicInteger completedCount = new AtomicInteger(0);
            PsstGenerateResponse response = psstDocumentService.generateDocument(request, (PsstSection section) -> {
                int count = completedCount.incrementAndGet();
                int progress = Math.min(90, 20 + count * 18);
                String title = section.sectionTitle() != null ? section.sectionTitle() : String.valueOf(section.sectionCode());
                session.send(StreamEvent.chunk(
                        "SECTION_READY",
                        progress,
                        title + " 섹션 초안이 생성되었습니다.",
                        section
                ));
            });
            session.send(StreamEvent.result(response));
        });
    }

    @PostMapping("/improve/one-click")
    @Operation(summary = "개선 제안 원클릭 반영", description = "FR-006: 채점 결과의 개선 제안 카드를 대상 섹션에만 반영하고 필요 시 자동 재채점 결과를 반환합니다.")
    public ImproveResponse applyOneClickImprovement(@Valid @RequestBody OneClickImproveRequest request) {
        return psstDocumentService.applyOneClickImprovement(request);
    }

    @PostMapping(value = "/improve/one-click/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "개선 제안 원클릭 반영 (SSE 스트리밍)", description = "대상 섹션 수정 및 자동 재채점 진행 상황을 SSE로 전송합니다.")
    public SseEmitter applyOneClickImprovementStream(@Valid @RequestBody OneClickImproveRequest request) {
        return SseStreamHelper.execute(aiTaskExecutor, session -> {
            session.send(StreamEvent.progress("APPLYING_IMPROVEMENT", 35, "선택한 개선 제안을 대상 섹션에 반영하고 있습니다."));
            if (request.shouldAutoRescore()) {
                session.send(StreamEvent.progress("PREPARING_RESCORE", 65, "수정된 섹션 반영 후 재채점 비교를 준비하고 있습니다."));
            }
            ImproveResponse response = psstDocumentService.applyOneClickImprovement(request);
            session.send(StreamEvent.result(response));
        });
    }

    @PostMapping("/improve/chat")
    @Operation(summary = "채팅 기반 섹션 수정", description = "FR-006: 사용자의 수정 지시에 따라 지정된 PSST 섹션만 정밀 수정합니다.")
    public ImproveResponse applyChatImprovement(@Valid @RequestBody ChatImproveRequest request) {
        return psstDocumentService.applyChatImprovement(request);
    }

    @PostMapping(value = "/improve/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "채팅 기반 섹션 수정 (SSE 스트리밍)", description = "채팅 기반 섹션 수정 진행 상황을 SSE로 전송합니다.")
    public SseEmitter applyChatImprovementStream(@Valid @RequestBody ChatImproveRequest request) {
        return SseStreamHelper.execute(aiTaskExecutor, session -> {
            session.send(StreamEvent.progress("REVISING_SECTION", 35, "수정 지시사항을 바탕으로 대상 PSST 섹션을 보완하고 있습니다."));
            if (request.shouldAutoRescore()) {
                session.send(StreamEvent.progress("PREPARING_RESCORE", 65, "수정 완료 후 재채점을 진행하고 있습니다."));
            }
            ImproveResponse response = psstDocumentService.applyChatImprovement(request);
            session.send(StreamEvent.result(response));
        });
    }
}
