package com.afkathon.psst.schema;

import java.util.List;

public record SampleIdeasSchema(
        String schemaVersion,
        List<SampleIdea> samples
) {
    public record SampleIdea(
            String sampleId,
            boolean featured,
            String title,
            String category,
            String targetProgram,
            String summary,
            String ideaPrompt
    ) {}
}
