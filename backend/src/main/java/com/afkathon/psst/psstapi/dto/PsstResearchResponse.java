package com.afkathon.psst.psstapi.dto;

import java.util.List;

public record PsstResearchResponse(
        String status,
        String slotId,
        List<ApiEvidence> evidence,
        String message,
        String reason,
        Boolean retryable
) {
    public PsstResearchResponse {
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
    }

    public static PsstResearchResponse found(String slotId, List<ApiEvidence> evidence) {
        return new PsstResearchResponse("found", slotId, evidence, null, null, null);
    }

    public static PsstResearchResponse needsInput(String slotId, String message, String reason, boolean retryable) {
        return new PsstResearchResponse("needs_input", slotId, List.of(), message, reason, retryable);
    }
}
