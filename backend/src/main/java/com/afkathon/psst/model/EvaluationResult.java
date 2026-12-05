package com.afkathon.psst.model;

import java.util.List;

public record EvaluationResult(
        String evaluationId,
        String evaluatedAt,
        String rubricVersion,
        int totalScore,
        int maxTotalScore,
        String grade,
        String overallFeedback,
        QualitativeFeedback qualitativeFeedback,
        List<CategoryScoreSummary> categorySummaries,
        List<CriterionEvaluation> items,
        ScoreComparison comparison
) {
    public EvaluationResult {
        categorySummaries = categorySummaries == null ? List.of() : List.copyOf(categorySummaries);
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record QualitativeFeedback(
            String strengths,
            String weaknesses,
            String narrativeAdvice
    ) {}

    public record CategoryScoreSummary(
            String categoryId,
            String categoryName,
            int score,
            int maxScore
    ) {}
}
