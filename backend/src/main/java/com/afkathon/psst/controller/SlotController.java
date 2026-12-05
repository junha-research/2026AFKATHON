package com.afkathon.psst.controller;

import com.afkathon.psst.dto.SlotChatRequest;
import com.afkathon.psst.dto.SlotChatResponse;
import com.afkathon.psst.dto.SlotExtractRequest;
import com.afkathon.psst.dto.SlotExtractResponse;
import com.afkathon.psst.dto.SlotResearchRequest;
import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.dto.StreamEvent;
import com.afkathon.psst.service.SlotWorkflowService;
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

@RestController
@RequestMapping("/api/v1/slots")
@Tag(name = "2. Slot & Research")
public class SlotController {

    private final SlotWorkflowService slotWorkflowService;
    private final ExecutorService aiTaskExecutor;

    public SlotController(
            SlotWorkflowService slotWorkflowService,
            @Qualifier("aiTaskExecutor") ExecutorService aiTaskExecutor
    ) {
        this.slotWorkflowService = slotWorkflowService;
        this.aiTaskExecutor = aiTaskExecutor;
    }

    @PostMapping("/extract")
    @Operation(summary = "PSST 슬롯 추출 및 초안 구성", description = "FR-002: 입력된 사업 아이디어에서 PSST 4대 영역 슬롯을 추출하고 채워진 항목과 추가 질문/웹 조사 필요 빈칸을 분류합니다.")
    public SlotExtractResponse extractSlots(@Valid @RequestBody SlotExtractRequest request) {
        return slotWorkflowService.extractSlots(request);
    }

    @PostMapping(value = "/extract/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "PSST 슬롯 추출 (SSE 스트리밍)", description = "진행 단계 이벤트(progress)와 최종 슬롯 추출 결과(result)를 SSE로 전송합니다.")
    public SseEmitter extractSlotsStream(@Valid @RequestBody SlotExtractRequest request) {
        return SseStreamHelper.execute(aiTaskExecutor, session -> {
            session.send(StreamEvent.progress("VALIDATING_IDEA", 15, "입력된 사업 아이디어를 검증하고 핵심 맥락을 파악하고 있습니다."));
            session.send(StreamEvent.progress("EXTRACTING_SLOTS", 45, "PSST 4대 영역(P·S·S·T) 슬롯 초안과 부족한 빈칸을 추출하고 있습니다."));
            SlotExtractResponse response = slotWorkflowService.extractSlots(request);
            session.send(StreamEvent.result(response));
        });
    }

    @PostMapping("/chat")
    @Operation(summary = "채팅 기반 빈칸 보완", description = "FR-003: 사용자의 채팅 답변을 관련 PSST 슬롯에 반영하고 다음 보완 질문을 반환합니다.")
    public SlotChatResponse processChat(@Valid @RequestBody SlotChatRequest request) {
        return slotWorkflowService.processChat(request);
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "채팅 기반 빈칸 보완 (SSE 스트리밍)", description = "슬롯 업데이트 진행 상황과 응답을 SSE로 전송합니다.")
    public SseEmitter processChatStream(@Valid @RequestBody SlotChatRequest request) {
        return SseStreamHelper.execute(aiTaskExecutor, session -> {
            session.send(StreamEvent.progress("ANALYZING_ANSWER", 25, "답변 내용을 분석해 반영할 PSST 슬롯을 찾고 있습니다."));
            session.send(StreamEvent.progress("UPDATING_SLOTS", 60, "관련 슬롯 내용과 완성도를 업데이트하고 있습니다."));
            SlotChatResponse response = slotWorkflowService.processChat(request);
            session.send(StreamEvent.result(response));
        });
    }

    @PostMapping("/research")
    @Operation(summary = "실시간 웹 조사 (Search Grounding)", description = "FR-003, NFR-002: 특정 슬롯에 대해 실시간 웹 검색을 수행하고 출처 URL 및 신뢰도 배지를 부여합니다.")
    public SlotResearchResponse researchSlot(@Valid @RequestBody SlotResearchRequest request) {
        return slotWorkflowService.researchSlot(request);
    }

    @PostMapping(value = "/research/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "실시간 웹 조사 (SSE 스트리밍)", description = "웹 검색·근거 검증 진행 단계와 조사 결과를 SSE로 전송합니다.")
    public SseEmitter researchSlotStream(@Valid @RequestBody SlotResearchRequest request) {
        return SseStreamHelper.execute(aiTaskExecutor, session -> {
            session.send(StreamEvent.progress("WEB_RESEARCHING", 30, "실시간 웹 검색을 통해 시장·경쟁사 통계와 출처를 조사하고 있습니다."));
            SlotResearchResponse response = slotWorkflowService.researchSlot(request);
            session.send(StreamEvent.progress("VERIFYING_CITATIONS", 85, "수집된 출처 URL과 신뢰도 배지를 검증하고 있습니다."));
            session.send(StreamEvent.result(response));
        });
    }
}
