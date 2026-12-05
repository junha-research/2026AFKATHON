package com.afkathon.psst.dto;

import com.afkathon.psst.model.EvaluationResult;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.SectionCode;

public record ImproveResponse(
        SectionCode updatedSectionCode,
        String appliedSuggestionId,
        String assistantMessage,
        String changeSummary,
        PsstSection previousSection,
        PsstSection updatedSection,
        PsstDocument updatedDocument,
        EvaluationResult reEvaluation,
        long elapsedMs
) {}
