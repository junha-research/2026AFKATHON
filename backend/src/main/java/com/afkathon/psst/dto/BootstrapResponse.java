package com.afkathon.psst.dto;

import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.RubricSchema;
import com.afkathon.psst.schema.SampleIdeasSchema;

import java.util.List;

public record BootstrapResponse(
        String serviceName,
        String serviceVersion,
        String aiMode,
        boolean authRequired,
        boolean serverPersistenceEnabled,
        SampleIdeasSchema.SampleIdea featuredSample,
        List<SampleIdeasSchema.SampleIdea> sampleIdeas,
        PsstSlotSchema slotSchema,
        RubricSchema rubricSchema,
        List<String> inputGuideExamples
) {}
