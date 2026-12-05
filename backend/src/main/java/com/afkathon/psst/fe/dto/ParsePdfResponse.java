package com.afkathon.psst.fe.dto;

public record ParsePdfResponse(
        String fileName,
        int pageCount,
        String extractedText,
        String summaryIdea
) {}
