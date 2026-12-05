package com.afkathon.psst.model;

import java.util.List;

public record DocumentTable(
        String caption,
        List<String> headers,
        List<List<String>> rows
) {
    public DocumentTable {
        headers = headers == null ? List.of() : List.copyOf(headers);
        rows = rows == null ? List.of() : rows.stream()
                .map(r -> r == null ? List.<String>of() : List.copyOf(r))
                .toList();
    }
}
