package com.afkathon.psst.fe.dto;

import java.util.List;

public record FePsstSectionDoc(
        String key,
        String code,
        String title,
        String summary,
        List<String> bullets,
        FePsstTable table,
        List<String> missingSlotLabels,
        List<FeResearchSource> sources
) {
    public FePsstSectionDoc {
        key = key == null ? "" : key;
        code = code == null ? "" : code;
        title = title == null ? "" : title;
        summary = summary == null ? "" : summary;
        bullets = bullets == null ? List.of() : List.copyOf(bullets);
        table = table == null ? new FePsstTable("", List.of(), List.of()) : table;
        missingSlotLabels = missingSlotLabels == null ? List.of() : List.copyOf(missingSlotLabels);
        sources = sources == null ? List.of() : List.copyOf(sources);
    }
}
