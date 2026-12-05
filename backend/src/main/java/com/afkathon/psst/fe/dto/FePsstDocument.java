package com.afkathon.psst.fe.dto;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record FePsstDocument(
        String projectTitle,
        String oneLineSummary,
        String generatedAt,
        Map<String, FePsstSectionDoc> sections,
        List<FeResearchSource> references
) {
    public FePsstDocument {
        projectTitle = projectTitle == null ? "" : projectTitle;
        oneLineSummary = oneLineSummary == null ? "" : oneLineSummary;
        generatedAt = generatedAt == null ? "" : generatedAt;
        sections = sections == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(sections));
        references = references == null ? List.of() : List.copyOf(references);
    }
}
