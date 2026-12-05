package com.afkathon.psst.model;

public record ItemScoreDelta(
        String criterionId,
        String criterionName,
        int beforeScore,
        int afterScore,
        int delta
) {}
