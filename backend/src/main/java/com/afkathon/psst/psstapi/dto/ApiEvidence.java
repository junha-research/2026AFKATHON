package com.afkathon.psst.psstapi.dto;

public record ApiEvidence(
        String id,
        String slotId,
        String quote,
        String url,
        String title,
        String proof
) {}
