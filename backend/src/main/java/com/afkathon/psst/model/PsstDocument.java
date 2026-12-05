package com.afkathon.psst.model;

import java.util.List;

public record PsstDocument(
        String documentId,
        String projectTitle,
        String targetProgram,
        int version,
        String generatedAt,
        List<ExecutiveSummaryItem> executiveSummary,
        List<String> tableOfContents,
        List<PsstSection> sections,
        List<SourceCitation> references,
        List<String> missingInputMarkers,
        String fullMarkdown
) {
    public PsstDocument {
        executiveSummary = executiveSummary == null ? List.of() : List.copyOf(executiveSummary);
        tableOfContents = tableOfContents == null ? List.of() : List.copyOf(tableOfContents);
        sections = sections == null ? List.of() : List.copyOf(sections);
        references = references == null ? List.of() : List.copyOf(references);
        missingInputMarkers = missingInputMarkers == null ? List.of() : List.copyOf(missingInputMarkers);
    }
}
