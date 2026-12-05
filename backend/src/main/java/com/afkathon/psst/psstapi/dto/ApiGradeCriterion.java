package com.afkathon.psst.psstapi.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

public record ApiGradeCriterion(
        String id,
        String label,
        int points,
        int maxPoints,
        @JsonInclude(JsonInclude.Include.ALWAYS) ApiDeduction deduction
) {}
