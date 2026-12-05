package com.afkathon.psst.fe.dto;

import java.util.List;

public record GradePsstRequest(
        FePsstDocument document,
        List<String> appliedSuggestionIds
) {}
