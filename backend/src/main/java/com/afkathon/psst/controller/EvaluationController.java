package com.afkathon.psst.controller;

import com.afkathon.psst.dto.EvaluateRequest;
import com.afkathon.psst.dto.EvaluateResponse;
import com.afkathon.psst.dto.StreamEvent;
import com.afkathon.psst.service.EvaluationService;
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
@RequestMapping("/api/v1/evaluation")
@Tag(name = "4. Rubric Evaluation")
public class EvaluationController {

    private final EvaluationService evaluationService;
    private final ExecutorService aiTaskExecutor;

    public EvaluationController(
            EvaluationService evaluationService,
            @Qualifier("aiTaskExecutor") ExecutorService aiTaskExecutor
    ) {
        this.evaluationService = evaluationService;
        this.aiTaskExecutor = aiTaskExecutor;
    }

    @PostMapping("/score")
    @Operation(summary = "추상화 심사 채점표 평가 및 Before→After 비교", description = "FR-005, FR-006: 100점 추상화 채점표 기준으로 항목별 점수, 감점 근거 원문 인용, 개선 제안 카드 및 이전 점수 대비 변화를 반환합니다.")
    public EvaluateResponse evaluate(@Valid @RequestBody EvaluateRequest request) {
        return evaluationService.evaluate(request);
    }

    @PostMapping(value = "/score/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "추상화 심사 채점표 평가 (SSE 스트리밍)", description = "채점 진행 상황 및 최종 평가 결과를 SSE로 전송합니다.")
    public SseEmitter evaluateStream(@Valid @RequestBody EvaluateRequest request) {
        return SseStreamHelper.execute(aiTaskExecutor, session -> {
            session.send(StreamEvent.progress("EVALUATING_RUBRIC", 30, "100점 추상화 심사 채점표 기준으로 PSST 문서를 평가하고 있습니다."));
            EvaluateResponse response = evaluationService.evaluate(request);
            session.send(StreamEvent.progress("BUILDING_SUGGESTIONS", 85, "감점 근거 원문 인용과 실행 가능한 개선 제안 카드를 정리하고 있습니다."));
            session.send(StreamEvent.result(response));
        });
    }
}
