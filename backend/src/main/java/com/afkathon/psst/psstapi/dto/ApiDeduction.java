package com.afkathon.psst.psstapi.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

public record ApiDeduction(
        String sectionId,
        @JsonInclude(JsonInclude.Include.ALWAYS) String quote,
        @JsonInclude(JsonInclude.Include.ALWAYS) String missingSlotId,
        String reason,
        String suggestion
) {}
