package com.afkathon.psst.fe.dto;

public record ApplyImprovementRequest(
        FePsstDocument document,
        FeImprovementSuggestion suggestion
) {}
