package com.afkathon.psst.psstapi.dto;

import java.util.List;

public record ApiDocument(
        String slotsVersion,
        List<ApiSlot> slots,
        List<ApiEvidence> evidence,
        String revision,
        List<ApiSection> sections
) {
    public ApiDocument {
        slots = slots == null ? List.of() : List.copyOf(slots);
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
        sections = sections == null ? List.of() : List.copyOf(sections);
    }
}
