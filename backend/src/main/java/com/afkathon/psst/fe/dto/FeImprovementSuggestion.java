package com.afkathon.psst.fe.dto;

import java.util.List;

public record FeImprovementSuggestion(
        String id,
        String criterionId,
        String targetSection,
        String title,
        String rationale,
        int expectedGain,
        List<String> proposedBullets,
        String proposedSummaryNote,
        boolean applied
) {
    public FeImprovementSuggestion {
        id = id == null ? "" : id;
        criterionId = criterionId == null ? "" : criterionId;
        targetSection = targetSection == null ? "P" : targetSection;
        title = title == null ? "" : title;
        rationale = rationale == null ? "" : rationale;
        if (proposedBullets == null || proposedBullets.isEmpty()) {
            String fallback = !rationale.isBlank() ? rationale : (!title.isBlank() ? title : "정량 근거 및 실행 계획 보강");
            proposedBullets = List.of(fallback);
        } else {
            proposedBullets = List.copyOf(proposedBullets);
        }
        proposedSummaryNote = proposedSummaryNote == null ? "" : proposedSummaryNote;
    }
}
