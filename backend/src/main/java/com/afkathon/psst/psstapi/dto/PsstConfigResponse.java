package com.afkathon.psst.psstapi.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record PsstConfigResponse(
        SlotsConfig slots,
        String rubricVersion,
        boolean aiConfigured
) {
    public record SlotsConfig(
            String version,
            List<ConfigSlot> slots
    ) {
        public SlotsConfig {
            slots = slots == null ? List.of() : List.copyOf(slots);
        }
    }

    public record ConfigSlot(
            String id,
            String sectionId,
            String label,
            String completeWhen,
            @JsonInclude(JsonInclude.Include.ALWAYS) ResearchConfig research
    ) {}

    public record ResearchConfig(
            String hint,
            List<String> domains
    ) {
        public ResearchConfig {
            domains = domains == null ? List.of() : List.copyOf(domains);
        }
    }
}
