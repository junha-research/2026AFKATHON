package com.afkathon.psst.fe.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record AnalyzeIdeaResponse(
        String projectTitle,
        List<FePsstSlot> slots,
        List<FeChatMessage> initialMessages,
        @JsonInclude(JsonInclude.Include.ALWAYS) String firstActiveSlotId
) {
    public AnalyzeIdeaResponse {
        slots = slots == null ? List.of() : List.copyOf(slots);
        initialMessages = initialMessages == null ? List.of() : List.copyOf(initialMessages);
    }
}
