package com.afkathon.psst.controller;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.dto.BootstrapResponse;
import com.afkathon.psst.dto.HealthResponse;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.RubricSchema;
import com.afkathon.psst.schema.SampleIdeasSchema;
import com.afkathon.psst.schema.SchemaRegistry;
import com.afkathon.psst.service.IdeaValidationService;
import com.afkathon.psst.service.ai.AiEngineRouter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "1. Meta & Bootstrap")
public class MetaController {

    private final AppProperties appProperties;
    private final AiEngineRouter aiEngineRouter;
    private final SchemaRegistry schemaRegistry;

    public MetaController(
            AppProperties appProperties,
            AiEngineRouter aiEngineRouter,
            SchemaRegistry schemaRegistry
    ) {
        this.appProperties = appProperties;
        this.aiEngineRouter = aiEngineRouter;
        this.schemaRegistry = schemaRegistry;
    }

    @GetMapping("/health")
    @Operation(summary = "서비스 헬스 및 활성 AI 모드 조회", description = "서버 상태, AI 실행 모드(gemini/mock), 스키마 버전, Rate Limit 활성화 여부를 반환합니다.")
    public HealthResponse health() {
        return new HealthResponse(
                "UP",
                appProperties.getServiceName(),
                appProperties.getServiceVersion(),
                aiEngineRouter.activeMode(),
                schemaRegistry.getSlotSchema().schemaVersion(),
                schemaRegistry.getRubricSchema().schemaVersion(),
                false,
                appProperties.getStorage().getExportDir(),
                Instant.now().toString()
        );
    }

    @GetMapping("/bootstrap")
    @Operation(summary = "비로그인 초기 진입 부트스트랩 데이터 조회", description = "FR-001: 로그인·API 키 없이 즉시 진입할 수 있도록 예시 아이디어, PSST 슬롯 스키마, 채점표 스키마, 입력 가이드를 일괄 반환합니다.")
    public BootstrapResponse bootstrap() {
        return new BootstrapResponse(
                appProperties.getServiceName(),
                appProperties.getServiceVersion(),
                aiEngineRouter.activeMode(),
                false,
                false,
                schemaRegistry.getFeaturedSample(),
                schemaRegistry.getSampleIdeasSchema().samples(),
                schemaRegistry.getSlotSchema(),
                schemaRegistry.getRubricSchema(),
                IdeaValidationService.INPUT_GUIDE_EXAMPLES
        );
    }

    @GetMapping("/samples")
    @Operation(summary = "예시 사업 아이디어 목록 조회", description = "첫 화면 '예시 아이디어로 체험하기'에 사용할 수 있는 대표 창업 아이디어 목록을 반환합니다.")
    public List<SampleIdeasSchema.SampleIdea> samples() {
        return schemaRegistry.getSampleIdeasSchema().samples();
    }

    @GetMapping("/schemas/slots")
    @Operation(summary = "승인된 PSST 슬롯 스키마 조회", description = "모두의 창업 4R 사업계획서 구조를 추상화한 PSST 슬롯 스키마를 반환합니다.")
    public PsstSlotSchema slotSchema() {
        return schemaRegistry.getSlotSchema();
    }

    @GetMapping("/schemas/rubric")
    @Operation(summary = "승인된 심사 채점표 스키마 조회", description = "강원창경 추상화 100점 심사 채점표 스키마를 반환합니다.")
    public RubricSchema rubricSchema() {
        return schemaRegistry.getRubricSchema();
    }
}
