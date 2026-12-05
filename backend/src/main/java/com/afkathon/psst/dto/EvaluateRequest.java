package com.afkathon.psst.dto;

import com.afkathon.psst.model.EvaluationResult;
import com.afkathon.psst.model.PsstDocument;
import jakarta.validation.constraints.NotNull;

public record EvaluateRequest(
        @NotNull(message = "채점할 PSST 사업계획서 문서가 필요합니다.")
        PsstDocument document,
        EvaluationResult previousEvaluation
) {}
