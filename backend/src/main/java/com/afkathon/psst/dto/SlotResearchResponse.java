package com.afkathon.psst.dto;

import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.ResearchStatus;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SourceCitation;

import java.util.List;

public record SlotResearchResponse(
        String slotId,
        ResearchStatus researchStatus,
        ConfidenceBadge badge,
        String badgeLabel,
        boolean retryable,
        String queryUsed,
        String summary,
        List<ResearchFinding> findings,
        List<SourceCitation> citations,
        SlotItem updatedSlot,
        String noticeMessage,
        long elapsedMs
) {
    public record ResearchFinding(
            String statement,
            ConfidenceBadge badge,
            String badgeLabel,
            String sourceUrl,
            String sourceTitle
    ) {}
}
