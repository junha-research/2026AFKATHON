package com.afkathon.psst.model;

public record ChatMessage(
        String role,
        String content,
        String timestamp,
        String relatedSlotId
) {}
