package com.afkathon.psst.fe.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record ChatSlotResponse(
        List<FePsstSlot> updatedSlots,
        @JsonInclude(JsonInclude.Include.ALWAYS) FePsstSlot targetSlot,
        @JsonInclude(JsonInclude.Include.ALWAYS) String nextActiveSlotId,
        FeChatMessage assistantMessage
) {
    public ChatSlotResponse {
        updatedSlots = updatedSlots == null ? List.of() : List.copyOf(updatedSlots);
    }
}
