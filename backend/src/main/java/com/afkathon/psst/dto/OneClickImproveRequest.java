package com.afkathon.psst.dto;

import com.afkathon.psst.model.EvaluationResult;
import com.afkathon.psst.model.ImprovementSuggestion;
import com.afkathon.psst.model.PsstDocument;
import jakarta.validation.constraints.NotNull;

public record OneClickImproveRequest(
        @NotNull(message = "개선할 PSST 사업계획서 문서가 필요합니다.")
        PsstDocument document,
        @NotNull(message = "적용할 개선 제안 카드 정보가 필요합니다.")
        ImprovementSuggestion suggestion,
        EvaluationResult previousEvaluation,
        Boolean autoRescore
) {
    public boolean shouldAutoRescore() {
        return autoRescore == null || autoRescore;
    }
}
