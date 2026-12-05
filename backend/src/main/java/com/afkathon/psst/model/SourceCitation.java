package com.afkathon.psst.model;

public record SourceCitation(
        String citationId,
        String title,
        String url,
        String domain,
        String snippet,
        ConfidenceBadge badge,
        String badgeLabel
) {
    public static SourceCitation of(String citationId, String title, String url, String domain, String snippet, ConfidenceBadge badge) {
        ConfidenceBadge effectiveBadge = badge != null ? badge : ConfidenceBadge.VERIFIED_SOURCE;
        return new SourceCitation(citationId, title, url, domain, snippet, effectiveBadge, effectiveBadge.getLabel());
    }
}
