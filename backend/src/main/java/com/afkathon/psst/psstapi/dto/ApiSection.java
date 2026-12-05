package com.afkathon.psst.psstapi.dto;

import java.util.List;

public record ApiSection(
        String id,
        List<ApiBlock> blocks
) {
    public ApiSection {
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
    }
}
