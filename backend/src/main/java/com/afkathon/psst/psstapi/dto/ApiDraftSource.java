package com.afkathon.psst.psstapi.dto;

import java.util.List;

public record ApiDraftSource(
        String slotsVersion,
        List<ApiSlot> slots,
        List<ApiEvidence> evidence
) {
    public ApiDraftSource {
        slots = slots == null ? List.of() : List.copyOf(slots);
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
    }
}
