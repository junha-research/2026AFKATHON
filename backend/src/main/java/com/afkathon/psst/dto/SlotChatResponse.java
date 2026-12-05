package com.afkathon.psst.dto;

import com.afkathon.psst.model.SlotItem;

import java.util.List;

public record SlotChatResponse(
        String assistantMessage,
        List<String> touchedSlotIds,
        List<SlotItem> updatedSlots,
        SlotExtractResponse.CompletionStats completionStats,
        SlotExtractResponse.RecommendedQuestion nextQuestion,
        boolean readyForGeneration,
        long elapsedMs
) {}
