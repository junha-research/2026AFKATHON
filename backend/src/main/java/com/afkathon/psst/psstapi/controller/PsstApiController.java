package com.afkathon.psst.psstapi.controller;

import com.afkathon.psst.psstapi.dto.ApiDraftSource;
import com.afkathon.psst.psstapi.dto.PsstAnalyzeRequest;
import com.afkathon.psst.psstapi.dto.PsstConfigResponse;
import com.afkathon.psst.psstapi.dto.PsstDraftResponse;
import com.afkathon.psst.psstapi.dto.PsstGradeRequest;
import com.afkathon.psst.psstapi.dto.PsstGradeResponse;
import com.afkathon.psst.psstapi.dto.PsstResearchRequest;
import com.afkathon.psst.psstapi.dto.PsstResearchResponse;
import com.afkathon.psst.psstapi.dto.PsstReviseRequest;
import com.afkathon.psst.psstapi.dto.PsstReviseResponse;
import com.afkathon.psst.psstapi.service.PsstApiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/psst")
@Tag(name = "0-A. Live FE API (/api/psst/*)")
public class PsstApiController {

    private final PsstApiService psstApiService;

    public PsstApiController(PsstApiService psstApiService) {
        this.psstApiService = psstApiService;
    }

    @GetMapping("/config")
    @Operation(summary = "승인된 PSST 슬롯 및 채점표 설정 조회", description = "라이브 FE가 사용하는 9개 슬롯 정의, 버전 및 채점표 버전을 반환합니다.")
    public PsstConfigResponse config() {
        return psstApiService.getConfig();
    }

    @PostMapping("/analyze")
    @Operation(summary = "사업 아이디어 분석 및 PSST 슬롯 매핑", description = "아이디어를 검증하고 9개 승인 슬롯(value/question)을 추출합니다.")
    public ApiDraftSource analyze(@RequestBody PsstAnalyzeRequest request) {
        return psstApiService.analyze(request);
    }

    @PostMapping("/research")
    @Operation(summary = "특정 슬롯 실시간 웹 조사 및 서명된 근거 생성", description = "슬롯별 근거를 검색하고 HMAC-SHA256 proof가 서명된 ApiEvidence를 반환합니다.")
    public PsstResearchResponse research(@RequestBody PsstResearchRequest request) {
        return psstApiService.research(request);
    }

    @PostMapping("/draft")
    @Operation(summary = "PSST 사업계획서 구조화 초안 생성", description = "slotsVersion과 서명된 evidence를 검증하고 4개 섹션(problem, solution, scaleUp, team)을 생성합니다.")
    public PsstDraftResponse draft(@RequestBody ApiDraftSource request) {
        return psstApiService.draft(request);
    }

    @PostMapping("/grade")
    @Operation(summary = "강원창경 100점 채점표 기반 PSST 문서 채점", description = "문서 렌더링 텍스트와 채점 기준(E-01~E-08)을 평가해 점수 및 감점 근거를 반환합니다.")
    public PsstGradeResponse grade(@RequestBody PsstGradeRequest request) {
        return psstApiService.grade(request);
    }

    @PostMapping("/revise")
    @Operation(summary = "특정 PSST 섹션 수정 (원클릭 개선 및 섹션 채팅)", description = "지정된 sectionId만 수정하고 새 revision을 발급합니다.")
    public PsstReviseResponse revise(@RequestBody PsstReviseRequest request) {
        return psstApiService.revise(request);
    }
}
