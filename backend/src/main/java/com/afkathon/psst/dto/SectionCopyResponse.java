package com.afkathon.psst.dto;

import com.afkathon.psst.model.SectionCode;

import java.util.List;

public record SectionCopyResponse(
        String projectTitle,
        List<SectionCopyItem> sections,
        String fullMarkdown,
        String referencesMarkdown
) {
    public record SectionCopyItem(
            SectionCode sectionCode,
            String sectionTitle,
            String markdown,
            String plainText
    ) {}
}
