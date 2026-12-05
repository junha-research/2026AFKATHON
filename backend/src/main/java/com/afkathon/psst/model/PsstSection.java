package com.afkathon.psst.model;

import java.util.List;

public record PsstSection(
        SectionCode sectionCode,
        String sectionTitle,
        String summary,
        List<PsstSubsection> subsections,
        String markdownContent,
        String plainTextContent
) {
    public PsstSection {
        subsections = subsections == null ? List.of() : List.copyOf(subsections);
    }
}
