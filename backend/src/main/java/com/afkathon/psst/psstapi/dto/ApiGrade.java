package com.afkathon.psst.psstapi.dto;

import java.util.List;

public record ApiGrade(
        String revision,
        String rubricVersion,
        String scorer,
        int total,
        int maxTotal,
        List<ApiGradeCriterion> criteria
) {
    public ApiGrade {
        criteria = criteria == null ? List.of() : List.copyOf(criteria);
    }
}
