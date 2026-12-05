package com.afkathon.psst.fe.dto;

public record EditSectionRequest(
        FePsstDocument document,
        String targetSection,
        String instruction
) {}
