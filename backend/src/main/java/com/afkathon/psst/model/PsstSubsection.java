package com.afkathon.psst.model;

import java.util.List;

public record PsstSubsection(
        String subsectionId,
        String title,
        List<String> paragraphs,
        List<String> bullets,
        List<DocumentTable> tables,
        List<String> sourceSlotIds,
        List<ConfidenceBadge> confidenceBadges,
        List<SourceCitation> citations,
        boolean hasMissingInputs
) {
    public PsstSubsection {
        paragraphs = paragraphs == null ? List.of() : List.copyOf(paragraphs);
        bullets = bullets == null ? List.of() : List.copyOf(bullets);
        tables = tables == null ? List.of() : List.copyOf(tables);
        sourceSlotIds = sourceSlotIds == null ? List.of() : List.copyOf(sourceSlotIds);
        confidenceBadges = confidenceBadges == null ? List.of() : List.copyOf(confidenceBadges);
        citations = citations == null ? List.of() : List.copyOf(citations);
    }
}
