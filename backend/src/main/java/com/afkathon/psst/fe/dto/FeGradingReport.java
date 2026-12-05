package com.afkathon.psst.fe.dto;

import java.util.List;

public record FeGradingReport(
        String id,
        String gradedAt,
        int totalScore,
        int maxTotalScore,
        String summaryFeedback,
        List<FeGradingCriterion> criteria
) {
    public FeGradingReport {
        id = id == null ? "" : id;
        gradedAt = gradedAt == null ? "" : gradedAt;
        summaryFeedback = summaryFeedback == null ? "" : summaryFeedback;
        criteria = criteria == null ? List.of() : List.copyOf(criteria);
    }
}
