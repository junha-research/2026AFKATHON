package com.afkathon.psst.dto;

import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.schema.PsstSlotSchema;

import java.util.List;

public record SlotExtractResponse(
        String projectTitle,
        String targetProgram,
        String ideaSummary,
        String aiMode,
        List<PsstSlotSchema.SectionDefinition> sections,
        List<SlotItem> slots,
        CompletionStats completionStats,
        List<RecommendedQuestion> nextRecommendedQuestions,
        long elapsedMs
) {
    public record CompletionStats(
            int totalSlots,
            int filledCount,
            int needsUserInputCount,
            int needsResearchCount,
            int completionPercent
    ) {}

    public record RecommendedQuestion(
            String slotId,
            String sectionCode,
            String slotTitle,
            String question,
            String inputPlaceholder,
            boolean researchable
    ) {}
}
