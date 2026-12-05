package com.afkathon.psst.fe.dto;

import java.util.List;

public record FePsstSlot(
        String id,
        String category,
        String label,
        String description,
        String value,
        String status,
        String questionPrompt,
        String researchQuery,
        List<FeResearchSource> sources,
        String reliability,
        String researchError
) {
    public FePsstSlot {
        id = id == null ? "" : id;
        category = category == null ? "P" : category;
        label = label == null ? "" : label;
        description = description == null ? "" : description;
        value = value == null ? "" : value;
        status = status == null ? "needs_question" : status;
        sources = sources == null ? List.of() : List.copyOf(sources);
    }
}
