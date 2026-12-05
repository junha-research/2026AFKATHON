package com.afkathon.psst.fe.dto;

import java.time.Instant;

public record FeResearchSource(
        String title,
        String url,
        String snippet,
        String badge,
        String retrievedAt
) {
    public FeResearchSource {
        title = title == null ? "" : title;
        url = url == null ? "" : url;
        snippet = snippet == null ? "" : snippet;
        badge = normalizeBadge(badge);
        retrievedAt = (retrievedAt == null || retrievedAt.isBlank()) ? Instant.now().toString() : retrievedAt;
    }

    private static String normalizeBadge(String raw) {
        if (raw == null || raw.isBlank()) {
            return "출처 확인됨";
        }
        String cleaned = raw.trim();
        if (cleaned.contains("사용자 입력 필요")) {
            return "사용자 입력 필요";
        }
        if (cleaned.contains("추정치")) {
            return "추정치";
        }
        if (cleaned.contains("출처 확인됨")) {
            return "출처 확인됨";
        }
        return cleaned;
    }
}
