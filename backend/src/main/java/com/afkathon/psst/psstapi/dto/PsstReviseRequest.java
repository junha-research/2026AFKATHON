package com.afkathon.psst.psstapi.dto;

public record PsstReviseRequest(
        ApiDocument document,
        String sectionId,
        String instruction
) {}
