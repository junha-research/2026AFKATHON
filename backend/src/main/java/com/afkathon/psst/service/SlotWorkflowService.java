package com.afkathon.psst.service;

import com.afkathon.psst.dto.SlotChatRequest;
import com.afkathon.psst.dto.SlotChatResponse;
import com.afkathon.psst.dto.SlotExtractRequest;
import com.afkathon.psst.dto.SlotExtractResponse;
import com.afkathon.psst.dto.SlotResearchRequest;
import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.exception.ApiException;
import com.afkathon.psst.model.ChatMessage;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SlotStatus;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.SchemaRegistry;
import com.afkathon.psst.service.ai.AiEngine;
import com.afkathon.psst.service.ai.AiEngineRouter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SlotWorkflowService {

    private static final Logger log = LoggerFactory.getLogger(SlotWorkflowService.class);

    private final SchemaRegistry schemaRegistry;
    private final IdeaValidationService ideaValidationService;
    private final HallucinationGuardService hallucinationGuardService;
    private final AiEngineRouter aiEngineRouter;

    public SlotWorkflowService(
            SchemaRegistry schemaRegistry,
            IdeaValidationService ideaValidationService,
            HallucinationGuardService hallucinationGuardService,
            AiEngineRouter aiEngineRouter
    ) {
        this.schemaRegistry = schemaRegistry;
        this.ideaValidationService = ideaValidationService;
        this.hallucinationGuardService = hallucinationGuardService;
        this.aiEngineRouter = aiEngineRouter;
    }

    public SlotExtractResponse extractSlots(SlotExtractRequest request) {
        long startNanos = System.nanoTime();
        String idea = ideaValidationService.validateAndNormalize(request != null ? request.idea() : null);
        String targetProgram = (request != null && hasText(request.targetProgram()))
                ? request.targetProgram().trim()
                : "정부지원사업 공통 PSST";
        String additionalContext = request != null ? request.additionalContext() : null;

        PsstSlotSchema schema = schemaRegistry.getSlotSchema();
        AiEngine engine = aiEngineRouter.resolve();
        AiEngine.SlotExtractionDraft draft = engine.extractSlots(idea, targetProgram, additionalContext, schema);

        String now = Instant.now().toString();
        Map<String, AiEngine.ExtractedSlotValue> draftValues =
                (draft != null && draft.slotValues() != null) ? draft.slotValues() : Map.of();

        List<PsstSlotSchema.SlotDefinition> definitions = schemaRegistry.getAllSlots();
        List<SlotItem> alignedSlots = new ArrayList<>(definitions.size());
        for (int i = 0; i < definitions.size(); i++) {
            PsstSlotSchema.SlotDefinition def = definitions.get(i);
            AiEngine.ExtractedSlotValue extracted = draftValues.get(def.id());
            alignedSlots.add(buildSlotFromDefinition(def, i + 1, idea, extracted, now));
        }

        SlotExtractResponse.CompletionStats stats = calculateStats(alignedSlots);
        List<SlotExtractResponse.RecommendedQuestion> questions = buildRecommendedQuestions(alignedSlots);

        String projectTitle = (draft != null && hasText(draft.projectTitle()))
                ? draft.projectTitle().trim()
                : "신규 창업 아이템 사업계획서";
        String ideaSummary = (draft != null && hasText(draft.ideaSummary()))
                ? draft.ideaSummary().trim()
                : idea;

        long elapsedMs = elapsedMillis(startNanos);
        return new SlotExtractResponse(
                projectTitle,
                targetProgram,
                ideaSummary,
                engine.providerName(),
                schema.sections(),
                List.copyOf(alignedSlots),
                stats,
                questions,
                elapsedMs
        );
    }

    public SlotChatResponse processChat(SlotChatRequest request) {
        long startNanos = System.nanoTime();
        PsstSlotSchema schema = schemaRegistry.getSlotSchema();
        List<SlotItem> alignedCurrent = alignSlotsWithSchema(request.slots(), request.idea());
        List<ChatMessage> history = request.chatHistory() != null ? request.chatHistory() : List.of();

        AiEngine engine = aiEngineRouter.resolve();
        AiEngine.SlotChatUpdate chatUpdate = engine.processSlotChat(
                request.idea(),
                alignedCurrent,
                history,
                request.userMessage(),
                request.targetSlotId(),
                schema
        );

        Map<String, AiEngine.ExtractedSlotValue> updates =
                (chatUpdate != null && chatUpdate.updatedValues() != null) ? chatUpdate.updatedValues() : Map.of();

        String now = Instant.now().toString();
        List<SlotItem> updatedSlots = new ArrayList<>(alignedCurrent.size());
        List<String> touchedSlotIds = new ArrayList<>();

        for (SlotItem current : alignedCurrent) {
            AiEngine.ExtractedSlotValue patch = updates.get(current.slotId());
            if (patch != null) {
                SlotItem merged = mergeSlotUpdate(current, patch, now);
                updatedSlots.add(merged);
                touchedSlotIds.add(current.slotId());
            } else {
                updatedSlots.add(current);
            }
        }

        SlotExtractResponse.CompletionStats stats = calculateStats(updatedSlots);
        List<SlotExtractResponse.RecommendedQuestion> remainingQuestions = buildRecommendedQuestions(updatedSlots);
        SlotExtractResponse.RecommendedQuestion nextQuestion =
                remainingQuestions.isEmpty() ? null : remainingQuestions.getFirst();

        boolean allRequiredFilled = updatedSlots.stream()
                .filter(SlotItem::required)
                .allMatch(s -> s.status() == SlotStatus.FILLED);
        boolean readyForGeneration = stats.filledCount() >= 5 || allRequiredFilled;

        String assistantMessage = (chatUpdate != null && hasText(chatUpdate.assistantMessage()))
                ? chatUpdate.assistantMessage().trim()
                : "입력하신 답변을 PSST 슬롯에 반영했습니다.";

        long elapsedMs = elapsedMillis(startNanos);
        return new SlotChatResponse(
                assistantMessage,
                List.copyOf(touchedSlotIds),
                List.copyOf(updatedSlots),
                stats,
                nextQuestion,
                readyForGeneration,
                elapsedMs
        );
    }

    public SlotResearchResponse researchSlot(SlotResearchRequest request) {
        long startNanos = System.nanoTime();
        PsstSlotSchema.SlotDefinition slotDef = schemaRegistry.findSlot(request.slotId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "UNKNOWN_SLOT_ID",
                        "알 수 없는 PSST 슬롯 ID입니다: " + request.slotId(),
                        false,
                        List.of("유효한 슬롯 ID(P-1-1 ~ T-4-2)를 지정해 주세요.")
                ));

        List<SlotItem> currentSlots = request.slots() != null ? request.slots() : List.of();
        SlotItem existingSlot = currentSlots.stream()
                .filter(s -> s != null && slotDef.id().equals(s.slotId()))
                .findFirst()
                .orElse(null);

        String effectiveQuery = resolveEffectiveQuery(request.customQuery(), existingSlot, request.idea(), slotDef);

        try {
            AiEngine engine = aiEngineRouter.resolve();
            AiEngine.RawResearchResult raw = engine.researchSlot(
                    request.idea(),
                    slotDef,
                    currentSlots,
                    effectiveQuery
            );

            long elapsedMs = elapsedMillis(startNanos);
            if (raw == null) {
                return hallucinationGuardService.enforceResearchGuardrails(
                        slotDef, existingSlot, effectiveQuery, "", List.of(), List.of(), false, elapsedMs
                );
            }

            String queryUsed = hasText(raw.queryUsed()) ? raw.queryUsed().trim() : effectiveQuery;
            boolean effectiveSearchSucceeded = raw.searchSucceeded();
            if ("mock".equals(aiEngineRouter.activeMode())
                    && !raw.searchSucceeded()
                    && (raw.citations() == null || raw.citations().isEmpty())) {
                effectiveSearchSucceeded = true;
            }
            return hallucinationGuardService.enforceResearchGuardrails(
                    slotDef,
                    existingSlot,
                    queryUsed,
                    raw.summary(),
                    raw.findings(),
                    raw.citations(),
                    effectiveSearchSucceeded,
                    elapsedMs
            );
        } catch (Exception ex) {
            log.warn("Slot research failed unexpectedly for slot {}: {}", slotDef.id(), ex.getMessage());
            long elapsedMs = elapsedMillis(startNanos);
            return hallucinationGuardService.enforceResearchGuardrails(
                    slotDef,
                    existingSlot,
                    effectiveQuery,
                    "",
                    List.of(),
                    List.of(),
                    false,
                    elapsedMs
            );
        }
    }

    public SlotExtractResponse.CompletionStats calculateStats(List<SlotItem> slots) {
        if (slots == null || slots.isEmpty()) {
            return new SlotExtractResponse.CompletionStats(0, 0, 0, 0, 0);
        }
        int total = slots.size();
        int filled = 0;
        int needsInput = 0;
        int needsResearch = 0;

        for (SlotItem slot : slots) {
            if (slot == null || slot.status() == null) {
                needsInput++;
                continue;
            }
            switch (slot.status()) {
                case FILLED -> filled++;
                case NEEDS_USER_INPUT -> needsInput++;
                case NEEDS_RESEARCH -> needsResearch++;
            }
        }
        int percent = (int) Math.round((filled * 100.0) / total);
        return new SlotExtractResponse.CompletionStats(total, filled, needsInput, needsResearch, percent);
    }

    private List<SlotItem> alignSlotsWithSchema(List<SlotItem> inputSlots, String idea) {
        Map<String, SlotItem> byId = new LinkedHashMap<>();
        if (inputSlots != null) {
            for (SlotItem item : inputSlots) {
                if (item != null && hasText(item.slotId())) {
                    byId.put(item.slotId(), item);
                }
            }
        }

        String now = Instant.now().toString();
        List<PsstSlotSchema.SlotDefinition> definitions = schemaRegistry.getAllSlots();
        List<SlotItem> aligned = new ArrayList<>(definitions.size());
        for (int i = 0; i < definitions.size(); i++) {
            PsstSlotSchema.SlotDefinition def = definitions.get(i);
            SlotItem existing = byId.get(def.id());
            if (existing != null) {
                aligned.add(normalizeExistingSlot(def, i + 1, existing));
            } else {
                aligned.add(buildSlotFromDefinition(def, i + 1, idea, null, now));
            }
        }
        return aligned;
    }

    private SlotItem normalizeExistingSlot(PsstSlotSchema.SlotDefinition def, int order, SlotItem existing) {
        List<String> tableNames = !existing.expectedTableNames().isEmpty()
                ? existing.expectedTableNames()
                : def.expectedTables().stream().map(PsstSlotSchema.ExpectedTable::name).toList();
        SlotStatus status = existing.status() != null ? existing.status() : SlotStatus.NEEDS_USER_INPUT;
        ConfidenceBadge badge = existing.confidenceBadge() != null
                ? existing.confidenceBadge()
                : (status == SlotStatus.FILLED ? ConfidenceBadge.USER_PROVIDED : ConfidenceBadge.USER_INPUT_REQUIRED);
        return new SlotItem(
                def.id(),
                def.sectionCode(),
                order,
                hasText(existing.title()) ? existing.title() : def.title(),
                hasText(existing.description()) ? existing.description() : def.description(),
                def.required(),
                def.researchable(),
                !existing.writingPattern().isEmpty() ? existing.writingPattern() : def.writingPattern(),
                tableNames,
                status,
                status.getKoreanLabel(),
                existing.content() != null ? existing.content() : "",
                badge,
                badge.getLabel(),
                hasText(existing.followUpQuestion()) ? existing.followUpQuestion() : def.followUpQuestion(),
                hasText(existing.inputPlaceholder()) ? existing.inputPlaceholder() : def.inputPlaceholder(),
                existing.recommendedSearchQuery(),
                existing.citations(),
                existing.updatedAt()
        );
    }

    private SlotItem buildSlotFromDefinition(
            PsstSlotSchema.SlotDefinition def,
            int order,
            String idea,
            AiEngine.ExtractedSlotValue extracted,
            String now
    ) {
        String content = (extracted != null && extracted.content() != null) ? extracted.content().trim() : "";
        SlotStatus status = (extracted != null && extracted.status() != null)
                ? extracted.status()
                : (def.researchable() ? SlotStatus.NEEDS_RESEARCH : SlotStatus.NEEDS_USER_INPUT);

        if (!def.researchable() && status == SlotStatus.NEEDS_RESEARCH) {
            status = SlotStatus.NEEDS_USER_INPUT;
        }
        if (status == SlotStatus.FILLED && content.isBlank()) {
            status = def.researchable() ? SlotStatus.NEEDS_RESEARCH : SlotStatus.NEEDS_USER_INPUT;
        }

        ConfidenceBadge badge;
        if (extracted != null && extracted.confidenceBadge() != null) {
            badge = extracted.confidenceBadge();
        } else {
            badge = (status == SlotStatus.FILLED) ? ConfidenceBadge.USER_PROVIDED : ConfidenceBadge.USER_INPUT_REQUIRED;
        }
        if (status == SlotStatus.FILLED && badge == ConfidenceBadge.USER_INPUT_REQUIRED) {
            badge = ConfidenceBadge.USER_PROVIDED;
        }
        if (status != SlotStatus.FILLED) {
            badge = ConfidenceBadge.USER_INPUT_REQUIRED;
        }

        String followUpQuestion = (extracted != null && hasText(extracted.followUpQuestion()))
                ? extracted.followUpQuestion().trim()
                : def.followUpQuestion();
        String recommendedQuery = (extracted != null && hasText(extracted.recommendedSearchQuery()))
                ? extracted.recommendedSearchQuery().trim()
                : (def.researchable() ? buildDefaultSearchQuery(idea, def) : null);

        List<String> tableNames = def.expectedTables().stream()
                .map(PsstSlotSchema.ExpectedTable::name)
                .toList();

        return new SlotItem(
                def.id(),
                def.sectionCode(),
                order,
                def.title(),
                def.description(),
                def.required(),
                def.researchable(),
                def.writingPattern(),
                tableNames,
                status,
                status.getKoreanLabel(),
                content,
                badge,
                badge.getLabel(),
                followUpQuestion,
                def.inputPlaceholder(),
                recommendedQuery,
                List.of(),
                now
        );
    }

    private SlotItem mergeSlotUpdate(SlotItem current, AiEngine.ExtractedSlotValue patch, String now) {
        String nextContent = hasText(patch.content()) ? patch.content().trim() : current.content();
        SlotStatus nextStatus = patch.status() != null ? patch.status() : SlotStatus.FILLED;
        if (nextStatus == SlotStatus.FILLED && !hasText(nextContent)) {
            nextStatus = current.researchable() ? SlotStatus.NEEDS_RESEARCH : SlotStatus.NEEDS_USER_INPUT;
        }

        ConfidenceBadge nextBadge = patch.confidenceBadge() != null ? patch.confidenceBadge() : current.confidenceBadge();
        if (nextStatus == SlotStatus.FILLED && (nextBadge == null || nextBadge == ConfidenceBadge.USER_INPUT_REQUIRED)) {
            nextBadge = ConfidenceBadge.USER_PROVIDED;
        } else if (nextStatus != SlotStatus.FILLED && nextBadge == null) {
            nextBadge = ConfidenceBadge.USER_INPUT_REQUIRED;
        }

        String nextQuestion = hasText(patch.followUpQuestion())
                ? patch.followUpQuestion().trim()
                : current.followUpQuestion();
        String nextQuery = hasText(patch.recommendedSearchQuery())
                ? patch.recommendedSearchQuery().trim()
                : current.recommendedSearchQuery();

        return new SlotItem(
                current.slotId(),
                current.sectionCode(),
                current.order(),
                current.title(),
                current.description(),
                current.required(),
                current.researchable(),
                current.writingPattern(),
                current.expectedTableNames(),
                nextStatus,
                nextStatus.getKoreanLabel(),
                nextContent,
                nextBadge,
                nextBadge.getLabel(),
                nextQuestion,
                current.inputPlaceholder(),
                nextQuery,
                current.citations(),
                now
        );
    }

    private List<SlotExtractResponse.RecommendedQuestion> buildRecommendedQuestions(List<SlotItem> slots) {
        return slots.stream()
                .filter(s -> s.status() != SlotStatus.FILLED)
                .sorted(Comparator
                        .comparingInt((SlotItem s) -> s.status() == SlotStatus.NEEDS_USER_INPUT ? 0 : 1)
                        .thenComparingInt(SlotItem::order))
                .map(s -> new SlotExtractResponse.RecommendedQuestion(
                        s.slotId(),
                        s.sectionCode().name(),
                        s.title(),
                        s.followUpQuestion(),
                        s.inputPlaceholder(),
                        s.researchable()
                ))
                .toList();
    }

    private String resolveEffectiveQuery(
            String customQuery,
            SlotItem existingSlot,
            String idea,
            PsstSlotSchema.SlotDefinition slotDef
    ) {
        if (hasText(customQuery)) {
            return customQuery.trim();
        }
        if (existingSlot != null && hasText(existingSlot.recommendedSearchQuery())) {
            return existingSlot.recommendedSearchQuery().trim();
        }
        return buildDefaultSearchQuery(idea, slotDef);
    }

    private String buildDefaultSearchQuery(String idea, PsstSlotSchema.SlotDefinition slotDef) {
        String cleaned = (idea == null ? "" : idea)
                .replaceAll("[^가-힣a-zA-Z0-9\\s]", " ")
                .trim()
                .replaceAll("\\s+", " ");
        String[] words = cleaned.isEmpty() ? new String[0] : cleaned.split(" ");
        StringBuilder kw = new StringBuilder();
        for (int i = 0; i < Math.min(5, words.length); i++) {
            if (i > 0) kw.append(" ");
            kw.append(words[i]);
        }
        return (kw + " " + slotDef.title() + " 한국 시장 통계 2025 2026").trim();
    }

    private long elapsedMillis(long startNanos) {
        return Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
