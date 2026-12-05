package com.afkathon.psst.model;

import java.util.List;

public record SlotItem(
        String slotId,
        SectionCode sectionCode,
        int order,
        String title,
        String description,
        boolean required,
        boolean researchable,
        List<String> writingPattern,
        List<String> expectedTableNames,
        SlotStatus status,
        String statusLabel,
        String content,
        ConfidenceBadge confidenceBadge,
        String confidenceBadgeLabel,
        String followUpQuestion,
        String inputPlaceholder,
        String recommendedSearchQuery,
        List<SourceCitation> citations,
        String updatedAt
) {
    public SlotItem {
        writingPattern = writingPattern == null ? List.of() : List.copyOf(writingPattern);
        expectedTableNames = expectedTableNames == null ? List.of() : List.copyOf(expectedTableNames);
        citations = citations == null ? List.of() : List.copyOf(citations);
        status = status == null ? SlotStatus.NEEDS_USER_INPUT : status;
        statusLabel = (statusLabel == null || statusLabel.isBlank()) ? status.getKoreanLabel() : statusLabel;
        confidenceBadge = confidenceBadge == null ? ConfidenceBadge.USER_INPUT_REQUIRED : confidenceBadge;
        confidenceBadgeLabel = (confidenceBadgeLabel == null || confidenceBadgeLabel.isBlank())
                ? confidenceBadge.getLabel()
                : confidenceBadgeLabel;
    }
}
