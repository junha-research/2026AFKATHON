package com.afkathon.psst.fe.dto;

import java.util.List;

public record FePsstTable(
        String caption,
        List<String> headers,
        List<List<String>> rows
) {
    public FePsstTable {
        caption = caption == null ? "" : caption;
        headers = headers == null ? List.of() : List.copyOf(headers);
        rows = rows == null ? List.of() : rows.stream()
                .map(r -> r == null ? List.<String>of() : List.copyOf(r))
                .toList();
    }
}
