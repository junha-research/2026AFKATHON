package com.afkathon.psst.fe.dto;

import java.util.List;

public record FeChatMessage(
        String id,
        String role,
        String content,
        String slotId,
        String sectionKey,
        String createdAt,
        List<FeResearchSource> sources
) {
    public FeChatMessage {
        role = role == null ? "assistant" : role;
        content = content == null ? "" : content;
        sources = sources == null ? null : List.copyOf(sources);
    }
}
