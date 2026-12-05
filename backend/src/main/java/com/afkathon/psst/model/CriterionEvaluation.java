package com.afkathon.psst.model;

import java.util.List;

public record CriterionEvaluation(
        String criterionId,
        String categoryId,
        String categoryName,
        SectionCode sectionCode,
        List<SectionCode> mappedSections,
        List<String> mappedSlots,
        String criterionName,
        int maxScore,
        int score,
        int deductedScore,
        List<String> strengths,
        List<DeductionItem> deductions,
        List<ImprovementSuggestion> suggestions
) {
    public CriterionEvaluation {
        mappedSections = mappedSections == null ? List.of() : List.copyOf(mappedSections);
        mappedSlots = mappedSlots == null ? List.of() : List.copyOf(mappedSlots);
        strengths = strengths == null ? List.of() : List.copyOf(strengths);
        deductions = deductions == null ? List.of() : List.copyOf(deductions);
        suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
    }
}
