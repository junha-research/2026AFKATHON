package com.afkathon.psst.psstapi.dto;

public record PsstReviseResponse(
        String baseRevision,
        String revision,
        ApiSection section
) {}
