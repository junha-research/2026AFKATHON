package com.afkathon.psst.model;

public record DeductionItem(
        String quote,
        SectionCode sectionCode,
        String subsectionId,
        String reason
) {}
