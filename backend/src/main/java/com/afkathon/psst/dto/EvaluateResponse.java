package com.afkathon.psst.dto;

import com.afkathon.psst.model.EvaluationResult;

public record EvaluateResponse(
        EvaluationResult evaluation,
        String aiMode,
        long elapsedMs
) {}
