package com.afkathon.psst.service.ai;

import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.model.ChatMessage;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.CriterionEvaluation;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SlotStatus;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.RubricSchema;

import java.util.List;
import java.util.Map;

public interface AiEngine {

    String providerName();

    SlotExtractionDraft extractSlots(
            String idea,
            String targetProgram,
            String additionalContext,
            PsstSlotSchema schema
    );

    SlotChatUpdate processSlotChat(
            String idea,
            List<SlotItem> currentSlots,
            List<ChatMessage> chatHistory,
            String userMessage,
            String targetSlotId,
            PsstSlotSchema schema
    );

    RawResearchResult researchSlot(
            String idea,
            PsstSlotSchema.SlotDefinition slotDef,
            List<SlotItem> currentSlots,
            String query
    );

    PsstSection generateSection(
            SectionCode sectionCode,
            String projectTitle,
            String targetProgram,
            String idea,
            List<SlotItem> sectionSlots,
            PsstSlotSchema schema
    );

    RawEvaluationDraft evaluateDocument(
            PsstDocument document,
            RubricSchema rubric
    );

    SectionImprovementDraft improveSection(
            PsstDocument document,
            SectionCode targetSectionCode,
            String instruction,
            String suggestionContext,
            List<ChatMessage> chatHistory
    );

    record SlotExtractionDraft(
            String projectTitle,
            String ideaSummary,
            Map<String, ExtractedSlotValue> slotValues
    ) {}

    record ExtractedSlotValue(
            SlotStatus status,
            String content,
            ConfidenceBadge confidenceBadge,
            String followUpQuestion,
            String recommendedSearchQuery
    ) {}

    record SlotChatUpdate(
            String assistantMessage,
            Map<String, ExtractedSlotValue> updatedValues
    ) {}

    record RawResearchResult(
            boolean searchSucceeded,
            String queryUsed,
            String summary,
            List<SlotResearchResponse.ResearchFinding> findings,
            List<SourceCitation> citations
    ) {}

    record RawEvaluationDraft(
            String overallFeedback,
            String strengthsSummary,
            String weaknessesSummary,
            String narrativeAdvice,
            List<CriterionEvaluation> items
    ) {}

    record SectionImprovementDraft(
            String assistantMessage,
            String changeSummary,
            PsstSection updatedSection
    ) {}
}
