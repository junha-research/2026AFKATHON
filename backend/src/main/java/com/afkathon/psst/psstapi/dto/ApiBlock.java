package com.afkathon.psst.psstapi.dto;

import java.util.List;

public record ApiBlock(
        String style,
        List<ApiPart> parts
) {
    public ApiBlock {
        parts = parts == null ? List.of() : List.copyOf(parts);
    }
}
