package com.afkathon.psst.dto;

import com.afkathon.psst.model.PsstDocument;

public record PsstGenerateResponse(
        PsstDocument document,
        String aiMode,
        int missingSlotCount,
        long elapsedMs
) {}
