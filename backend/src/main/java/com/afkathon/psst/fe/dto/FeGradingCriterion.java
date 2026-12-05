package com.afkathon.psst.fe.dto;

import java.util.List;

public record FeGradingCriterion(
        String id,
        String category,
        String name,
        String description,
        int maxScore,
        int score,
        String deductionReason,
        String quotedEvidence,
        List<FeImprovementSuggestion> suggestions
) {
    public FeGradingCriterion {
        id = id == null ? "" : id;
        category = category == null ? "P" : category;
        name = name == null ? "" : name;
        description = description == null ? "" : description;
        deductionReason = deductionReason == null ? "" : deductionReason;
        quotedEvidence = quotedEvidence == null ? "" : quotedEvidence;
        suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
    }
}
