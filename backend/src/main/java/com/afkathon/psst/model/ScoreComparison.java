package com.afkathon.psst.model;

import java.util.List;

public record ScoreComparison(
        int beforeTotalScore,
        int afterTotalScore,
        int totalDelta,
        List<ItemScoreDelta> itemDeltas
) {
    public ScoreComparison {
        itemDeltas = itemDeltas == null ? List.of() : List.copyOf(itemDeltas);
    }
}
