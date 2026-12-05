package com.afkathon.psst.psstapi.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

public record ApiSlot(
        String id,
        @JsonInclude(JsonInclude.Include.ALWAYS) ApiSlotValue value,
        @JsonInclude(JsonInclude.Include.ALWAYS) String question
) {}
