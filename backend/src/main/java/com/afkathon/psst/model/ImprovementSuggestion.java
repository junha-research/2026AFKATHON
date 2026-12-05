package com.afkathon.psst.model;

public record ImprovementSuggestion(
        String suggestionId,
        String criterionId,
        SectionCode targetSectionCode,
        String targetSubsectionId,
        String title,
        String description,
        int expectedScoreGain,
        String actionPrompt
) {}
