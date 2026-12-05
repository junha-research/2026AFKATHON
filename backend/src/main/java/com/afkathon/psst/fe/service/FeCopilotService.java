package com.afkathon.psst.fe.service;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.dto.SlotExtractRequest;
import com.afkathon.psst.dto.SlotExtractResponse;
import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.exception.ApiException;
import com.afkathon.psst.fe.dto.AnalyzeIdeaRequest;
import com.afkathon.psst.fe.dto.AnalyzeIdeaResponse;
import com.afkathon.psst.fe.dto.ApplyImprovementRequest;
import com.afkathon.psst.fe.dto.ChatSlotRequest;
import com.afkathon.psst.fe.dto.ChatSlotResponse;
import com.afkathon.psst.fe.dto.EditSectionRequest;
import com.afkathon.psst.fe.dto.FeChatMessage;
import com.afkathon.psst.fe.dto.FeGradingCriterion;
import com.afkathon.psst.fe.dto.FeGradingReport;
import com.afkathon.psst.fe.dto.FeImprovementSuggestion;
import com.afkathon.psst.fe.dto.FePsstDocument;
import com.afkathon.psst.fe.dto.FePsstSectionDoc;
import com.afkathon.psst.fe.dto.FePsstSlot;
import com.afkathon.psst.fe.dto.FePsstTable;
import com.afkathon.psst.fe.dto.FeResearchSource;
import com.afkathon.psst.fe.dto.GeneratePsstRequest;
import com.afkathon.psst.fe.dto.GradePsstRequest;
import com.afkathon.psst.fe.dto.ResearchSlotRequest;
import com.afkathon.psst.model.ChatMessage;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.CriterionEvaluation;
import com.afkathon.psst.model.DeductionItem;
import com.afkathon.psst.model.DocumentTable;
import com.afkathon.psst.model.EvaluationResult;
import com.afkathon.psst.model.ImprovementSuggestion;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.PsstSubsection;
import com.afkathon.psst.model.ResearchStatus;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SlotStatus;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.psstapi.dto.ApiDraftSource;
import com.afkathon.psst.psstapi.dto.ApiEvidence;
import com.afkathon.psst.psstapi.dto.ApiSlot;
import com.afkathon.psst.psstapi.dto.ApiSlotValue;
import com.afkathon.psst.psstapi.dto.PsstAnalyzeRequest;
import com.afkathon.psst.psstapi.dto.PsstResearchRequest;
import com.afkathon.psst.psstapi.dto.PsstResearchResponse;
import com.afkathon.psst.psstapi.service.AiServerProxyClient;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.RubricSchema;
import com.afkathon.psst.schema.SchemaRegistry;
import com.afkathon.psst.service.EvaluationService;
import com.afkathon.psst.service.HallucinationGuardService;
import com.afkathon.psst.service.SlotWorkflowService;
import com.afkathon.psst.service.ai.AiEngine;
import com.afkathon.psst.service.ai.AiEngineRouter;
import com.afkathon.psst.service.ai.GeminiApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;

/**
 * docs/BE_API_SPEC.md 에 정의된 FE 직접 연동용 7개 JSON 엔드포인트 오케스트레이션 서비스.
 */
@Service
public class FeCopilotService {

    private static final Logger log = LoggerFactory.getLogger(FeCopilotService.class);
    private static final List<SectionCode> CANONICAL_SECTIONS = List.of(
            SectionCode.P, SectionCode.S1, SectionCode.S2, SectionCode.T
    );
    private static final String MISSING_MARKER = HallucinationGuardService.USER_INPUT_PLACEHOLDER;

    private final SchemaRegistry schemaRegistry;
    private final SlotWorkflowService slotWorkflowService;
    private final HallucinationGuardService hallucinationGuardService;
    private final EvaluationService evaluationService;
    private final AiEngineRouter aiEngineRouter;
    private final GeminiApiClient geminiApiClient;
    private final AppProperties appProperties;
    private final ExecutorService aiTaskExecutor;
    private final AiServerProxyClient aiServerProxyClient;

    public FeCopilotService(
            SchemaRegistry schemaRegistry,
            SlotWorkflowService slotWorkflowService,
            HallucinationGuardService hallucinationGuardService,
            EvaluationService evaluationService,
            AiEngineRouter aiEngineRouter,
            GeminiApiClient geminiApiClient,
            AppProperties appProperties,
            @Qualifier("aiTaskExecutor") ExecutorService aiTaskExecutor,
            AiServerProxyClient aiServerProxyClient
    ) {
        this.schemaRegistry = schemaRegistry;
        this.slotWorkflowService = slotWorkflowService;
        this.hallucinationGuardService = hallucinationGuardService;
        this.evaluationService = evaluationService;
        this.aiEngineRouter = aiEngineRouter;
        this.geminiApiClient = geminiApiClient;
        this.appProperties = appProperties;
        this.aiTaskExecutor = aiTaskExecutor;
        this.aiServerProxyClient = aiServerProxyClient;
    }

    // -------------------------------------------------------------------------
    // 4.2 POST /api/analyze-idea
    // -------------------------------------------------------------------------
    public AnalyzeIdeaResponse analyzeIdea(AnalyzeIdeaRequest req) {
        String rawIdea = req != null ? req.idea() : null;
        String now = Instant.now().toString();
        String projectTitle;
        List<FePsstSlot> feSlots;

        if (aiServerProxyClient.isEnabled()) {
            ApiDraftSource draftSource = aiServerProxyClient.post(
                    "/api/psst/analyze",
                    new PsstAnalyzeRequest(rawIdea),
                    ApiDraftSource.class
            );
            projectTitle = deriveDefaultTitle(rawIdea != null ? rawIdea.trim() : "");
            feSlots = convertApiSlotsToFeSlots(draftSource, rawIdea);
        } else {
            SlotExtractResponse extracted = slotWorkflowService.extractSlots(new SlotExtractRequest(rawIdea, null, null));
            projectTitle = extracted.projectTitle();
            feSlots = extracted.slots().stream()
                    .map(slot -> toFeSlot(slot, now))
                    .toList();
        }

        FePsstSlot firstActive = feSlots.stream()
                .filter(s -> "needs_question".equals(s.status()))
                .findFirst()
                .orElseGet(() -> feSlots.stream()
                        .filter(s -> !"filled".equals(s.status()))
                        .findFirst()
                        .orElse(null));

        long filledCount = feSlots.stream().filter(s -> "filled".equals(s.status())).count();
        long researchCount = feSlots.stream().filter(s -> "needs_research".equals(s.status())).count();
        long questionCount = feSlots.stream().filter(s -> "needs_question".equals(s.status())).count();

        List<FeChatMessage> initialMessages = new ArrayList<>();
        initialMessages.add(new FeChatMessage(
                makeId("msg"),
                "assistant",
                String.format(
                        "아이디어를 PSST %d개 핵심 슬롯으로 분해했습니다. 현재 %d개 슬롯이 초안으로 채워졌고, 웹 조사 가능 항목 %d개와 추가 질문 항목 %d개가 남아 있습니다.",
                        feSlots.size(), filledCount, researchCount, questionCount
                ),
                null,
                null,
                now,
                null
        ));

        if (firstActive != null && hasText(firstActive.questionPrompt())) {
            initialMessages.add(new FeChatMessage(
                    makeId("msg"),
                    "assistant",
                    String.format(
                            "[%s · %s] %s",
                            categoryShortLabel(firstActive.category()),
                            firstActive.label(),
                            firstActive.questionPrompt()
                    ),
                    firstActive.id(),
                    firstActive.category(),
                    now,
                    null
            ));
        }

        return new AnalyzeIdeaResponse(
                projectTitle,
                feSlots,
                List.copyOf(initialMessages),
                firstActive != null ? firstActive.id() : null
        );
    }

    // -------------------------------------------------------------------------
    // 4.3 POST /api/research-slot
    // -------------------------------------------------------------------------
    public FePsstSlot researchSlot(ResearchSlotRequest req) {
        if (req == null || req.slot() == null || !hasText(req.slot().id())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SLOT",
                    "조사할 PSST 슬롯 정보(slot.id)가 누락되었습니다.",
                    false,
                    List.of("유효한 PsstSlot 객체를 함께 전달해 주세요.")
            );
        }
        if (!hasText(req.idea())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "MISSING_IDEA",
                    "실시간 웹 조사를 수행할 사업 아이디어 원문(idea)이 누락되었습니다.",
                    false,
                    List.of("원문 아이디어 텍스트를 포함해 요청해 주세요.")
            );
        }

        FePsstSlot inputSlot = req.slot();
        String idea = req.idea().trim();

        PsstSlotSchema.SlotDefinition slotDef = schemaRegistry.findSlot(inputSlot.id())
                .orElseGet(() -> buildSyntheticSlotDef(inputSlot));

        SlotItem existingSlot = toInternalSlot(inputSlot, 1);
        String effectiveQuery = hasText(inputSlot.researchQuery())
                ? inputSlot.researchQuery().trim()
                : buildDefaultSearchQuery(idea, slotDef);

        if (aiServerProxyClient.isEnabled() && slotDef.researchable()) {
            PsstResearchResponse proxyRes = aiServerProxyClient.post(
                    "/api/psst/research",
                    new PsstResearchRequest(inputSlot.id(), effectiveQuery),
                    PsstResearchResponse.class
            );
            if ("found".equals(proxyRes.status()) && proxyRes.evidence() != null && !proxyRes.evidence().isEmpty()) {
                String retrievedAt = Instant.now().toString();
                List<FeResearchSource> feSources = proxyRes.evidence().stream()
                        .map(ev -> new FeResearchSource(
                                nonBlank(ev.title(), hallucinationGuardService.extractDomain(ev.url())),
                                ev.url(),
                                ev.quote(),
                                "출처 확인됨",
                                retrievedAt
                        ))
                        .toList();
                String researchedValue = proxyRes.evidence().stream()
                        .map(ApiEvidence::quote)
                        .filter(this::hasText)
                        .collect(java.util.stream.Collectors.joining("\n"));
                return new FePsstSlot(
                        inputSlot.id(),
                        nonBlank(inputSlot.category(), slotDef.sectionCode().name()),
                        nonBlank(inputSlot.label(), slotDef.title()),
                        nonBlank(inputSlot.description(), slotDef.description()),
                        researchedValue,
                        "filled",
                        nonBlank(inputSlot.questionPrompt(), slotDef.promptQuestion()),
                        effectiveQuery,
                        feSources,
                        "출처 확인됨",
                        null
                );
            }
            String preservedValue = isCleanUserValue(inputSlot.value()) ? inputSlot.value().trim() : "";
            return new FePsstSlot(
                    inputSlot.id(),
                    nonBlank(inputSlot.category(), slotDef.sectionCode().name()),
                    nonBlank(inputSlot.label(), slotDef.title()),
                    nonBlank(inputSlot.description(), slotDef.description()),
                    preservedValue,
                    "needs_user_input",
                    nonBlank(inputSlot.questionPrompt(), slotDef.promptQuestion()),
                    effectiveQuery,
                    List.of(),
                    "사용자 입력 필요",
                    nonBlank(proxyRes.message(),
                            "실시간 웹 검색에서 검증된 통계 출처를 찾지 못했습니다. 직접 입력하거나 다시 시도해 주세요.")
            );
        }

        long startNanos = System.nanoTime();
        SlotResearchResponse guarded;
        try {
            AiEngine.RawResearchResult raw = aiEngineRouter.resolve().researchSlot(
                    idea, slotDef, List.of(existingSlot), effectiveQuery
            );
            long elapsedMs = elapsedMillis(startNanos);
            if (raw == null) {
                guarded = hallucinationGuardService.enforceResearchGuardrails(
                        slotDef, existingSlot, effectiveQuery, "", List.of(), List.of(), false, elapsedMs
                );
            } else {
                String queryUsed = hasText(raw.queryUsed()) ? raw.queryUsed().trim() : effectiveQuery;
                guarded = hallucinationGuardService.enforceResearchGuardrails(
                        slotDef, existingSlot, queryUsed, raw.summary(), raw.findings(), raw.citations(), raw.searchSucceeded(), elapsedMs
                );
            }
        } catch (Exception ex) {
            log.warn("FE slot research failed for slot {}: {}", inputSlot.id(), ex.getMessage());
            guarded = hallucinationGuardService.enforceResearchGuardrails(
                    slotDef, existingSlot, effectiveQuery, "", List.of(), List.of(), false, elapsedMillis(startNanos)
            );
        }

        if (guarded.researchStatus() == ResearchStatus.NO_RELIABLE_SOURCE
                || guarded.researchStatus() == ResearchStatus.FAILED_RETRYABLE
                || guarded.citations().isEmpty()) {
            String preservedValue = isCleanUserValue(inputSlot.value()) ? inputSlot.value().trim() : "";
            return new FePsstSlot(
                    inputSlot.id(),
                    nonBlank(inputSlot.category(), slotDef.sectionCode().name()),
                    nonBlank(inputSlot.label(), slotDef.title()),
                    nonBlank(inputSlot.description(), slotDef.description()),
                    preservedValue,
                    "needs_user_input",
                    nonBlank(inputSlot.questionPrompt(), slotDef.promptQuestion()),
                    effectiveQuery,
                    List.of(),
                    "사용자 입력 필요",
                    nonBlank(guarded.noticeMessage(),
                            "실시간 웹 검색에서 검증된 통계 출처를 찾지 못했습니다. 직접 입력하거나 다시 시도해 주세요.")
            );
        }

        String retrievedAt = Instant.now().toString();
        List<FeResearchSource> feSources = guarded.citations().stream()
                .map(c -> toFeSource(c, retrievedAt))
                .toList();

        boolean hasVerified = feSources.stream().anyMatch(s -> "출처 확인됨".equals(s.badge()));
        String reliability = hasVerified ? "출처 확인됨" : "추정치";
        String researchedValue = (guarded.updatedSlot() != null && hasText(guarded.updatedSlot().content()))
                ? guarded.updatedSlot().content().trim()
                : guarded.summary();

        return new FePsstSlot(
                inputSlot.id(),
                nonBlank(inputSlot.category(), slotDef.sectionCode().name()),
                nonBlank(inputSlot.label(), slotDef.title()),
                nonBlank(inputSlot.description(), slotDef.description()),
                researchedValue,
                "filled",
                nonBlank(inputSlot.questionPrompt(), slotDef.promptQuestion()),
                guarded.queryUsed(),
                feSources,
                reliability,
                null
        );
    }

    // -------------------------------------------------------------------------
    // 4.4 POST /api/chat-slot
    // -------------------------------------------------------------------------
    public ChatSlotResponse chatSlot(ChatSlotRequest req) {
        if (req == null || !hasText(req.userText())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_USER_TEXT",
                    "채팅 답변 내용(userText)을 입력해 주세요.",
                    false,
                    List.of("빈칸 슬롯에 반영할 답변 텍스트를 입력해 주세요.")
            );
        }
        if (req.slots() == null || req.slots().isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_SLOTS",
                    "현재 PSST 슬롯 목록(slots)이 비어 있습니다.",
                    false,
                    List.of("먼저 /api/analyze-idea 로 슬롯을 생성해 주세요.")
            );
        }

        String userText = req.userText().trim();
        List<FePsstSlot> inputSlots = req.slots();
        FePsstSlot target = resolveChatTargetSlot(inputSlots, req.activeSlotId(), userText);

        String mergedValue = mergeUserReplyIntoSlotValue(target.value(), userText);
        if ("gemini".equals(aiEngineRouter.activeMode())) {
            mergedValue = refineChatSlotWithGeminiOrFallback(target, inputSlots, userText, mergedValue);
        }

        FePsstSlot updatedTarget = new FePsstSlot(
                target.id(),
                target.category(),
                target.label(),
                target.description(),
                mergedValue,
                "filled",
                target.questionPrompt(),
                target.researchQuery(),
                target.sources(),
                target.sources().isEmpty() ? null : target.reliability(),
                null
        );

        List<FePsstSlot> updatedSlots = inputSlots.stream()
                .map(s -> s.id().equals(target.id()) ? updatedTarget : s)
                .toList();

        FePsstSlot nextSlot = updatedSlots.stream()
                .filter(s -> !s.id().equals(updatedTarget.id()))
                .filter(s -> "needs_question".equals(s.status()) || "needs_user_input".equals(s.status()))
                .findFirst()
                .orElse(null);

        String assistantContent = nextSlot != null
                ? String.format(
                "'%s' 슬롯에 답변을 반영했습니다.\n\n다음 빈칸을 채워볼까요? [%s · %s]\n%s",
                updatedTarget.label(),
                categoryShortLabel(nextSlot.category()),
                nextSlot.label(),
                nonBlank(nextSlot.questionPrompt(), nextSlot.description()))
                : String.format(
                "'%s' 슬롯에 답변을 반영했습니다. 모든 질문형 빈칸이 채워졌으니 이제 'PSST 사업계획서 생성'을 눌러 문서를 확인해 보세요!",
                updatedTarget.label());

        FeChatMessage assistantMessage = new FeChatMessage(
                makeId("msg"),
                "assistant",
                assistantContent,
                nextSlot != null ? nextSlot.id() : null,
                nextSlot != null ? nextSlot.category() : updatedTarget.category(),
                Instant.now().toString(),
                null
        );

        return new ChatSlotResponse(
                List.copyOf(updatedSlots),
                updatedTarget,
                nextSlot != null ? nextSlot.id() : null,
                assistantMessage
        );
    }

    // -------------------------------------------------------------------------
    // 4.5 POST /api/generate-psst
    // -------------------------------------------------------------------------
    public FePsstDocument generatePsst(GeneratePsstRequest req) {
        if (req == null || req.slots() == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_GENERATE_REQUEST",
                    "사업계획서 생성을 위한 슬롯 목록(slots)이 누락되었습니다.",
                    false,
                    List.of("빈 배열([])이라도 slots 필드를 포함해 요청해 주세요.")
            );
        }

        String ideaInput = req.ideaInput() != null ? req.ideaInput().trim() : "";
        String projectTitle = nonBlank(req.projectTitle(), deriveDefaultTitle(ideaInput));
        PsstSlotSchema schema = schemaRegistry.getSlotSchema();
        AiEngine engine = aiEngineRouter.resolve();
        String retrievedAt = Instant.now().toString();

        Map<SectionCode, List<FePsstSlot>> feSlotsBySection = new LinkedHashMap<>();
        for (SectionCode code : CANONICAL_SECTIONS) {
            feSlotsBySection.put(code, new ArrayList<>());
        }
        for (FePsstSlot slot : req.slots()) {
            if (slot == null) continue;
            SectionCode code = parseSectionCode(slot.category(), SectionCode.P);
            feSlotsBySection.get(code).add(slot);
        }

        Map<SectionCode, CompletableFuture<FePsstSectionDoc>> futures = new LinkedHashMap<>();
        for (SectionCode code : CANONICAL_SECTIONS) {
            List<FePsstSlot> rawSectionFeSlots = feSlotsBySection.get(code);
            List<FePsstSlot> effectiveFeSlots = rawSectionFeSlots.isEmpty()
                    ? buildDefaultFeSlotsForSection(code)
                    : rawSectionFeSlots;

            List<SlotItem> internalSectionSlots = new ArrayList<>(effectiveFeSlots.size());
            for (int i = 0; i < effectiveFeSlots.size(); i++) {
                internalSectionSlots.add(toInternalSlot(effectiveFeSlots.get(i), i + 1));
            }

            futures.put(code, CompletableFuture.supplyAsync(() -> {
                PsstSection generated = engine.generateSection(
                        code,
                        projectTitle,
                        "정부지원사업 공통 PSST",
                        ideaInput,
                        internalSectionSlots,
                        schema
                );
                return toFeSectionDoc(code, projectTitle, effectiveFeSlots, generated, retrievedAt);
            }, aiTaskExecutor));
        }

        try {
            CompletableFuture.allOf(futures.values().toArray(CompletableFuture[]::new)).join();
        } catch (CompletionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof ApiException apiEx) {
                throw apiEx;
            }
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "PSST_GENERATION_FAILED",
                    "PSST 사업계획서 생성 중 오류가 발생했습니다. 다시 시도해 주세요.",
                    true,
                    List.of("잠시 후 다시 시도해 주세요.")
            );
        }

        Map<String, FePsstSectionDoc> orderedSections = new LinkedHashMap<>();
        List<FeResearchSource> allSources = new ArrayList<>();
        for (SectionCode code : CANONICAL_SECTIONS) {
            FePsstSectionDoc secDoc = futures.get(code).join();
            orderedSections.put(code.name(), secDoc);
            allSources.addAll(secDoc.sources());
        }
        for (FePsstSlot slot : req.slots()) {
            if (slot != null && slot.sources() != null) {
                allSources.addAll(slot.sources());
            }
        }

        return new FePsstDocument(
                projectTitle,
                ideaInput,
                Instant.now().toString(),
                orderedSections,
                deduplicateFeSources(allSources)
        );
    }

    // -------------------------------------------------------------------------
    // 4.6 POST /api/grade-psst
    // -------------------------------------------------------------------------
    public FeGradingReport gradePsst(GradePsstRequest req) {
        if (req == null || req.document() == null || req.document().sections() == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DOCUMENT",
                    "채점할 PSST 문서(document.sections)가 누락되었습니다.",
                    false,
                    List.of("P, S1, S2, T 섹션이 포함된 PsstDocument 객체를 전달해 주세요.")
            );
        }

        FePsstDocument feDoc = req.document();
        Set<String> appliedIds = normalizeAppliedIds(req.appliedSuggestionIds());

        PsstDocument internalDoc = toInternalDocument(feDoc);
        EvaluationResult evalResult = evaluationService.evaluateInternal(internalDoc, null);

        List<FeGradingCriterion> criteria = new ArrayList<>();
        for (CriterionEvaluation item : evalResult.items()) {
            String criterionId = item.criterionId();
            RubricSchema.CriterionView rubricDef = schemaRegistry.findCriterion(criterionId).orElse(null);
            String categoryKey = item.sectionCode() != null ? item.sectionCode().name() : "P";
            FePsstSectionDoc sectionDoc = feDoc.sections().get(categoryKey);

            String primarySugId = "sug-" + criterionId;
            boolean alreadyApplied = appliedIds.contains(primarySugId.toLowerCase(Locale.ROOT));

            int score = item.score();

            String description = rubricDef != null && !rubricDef.checkpoints().isEmpty()
                    ? String.join(" · ", rubricDef.checkpoints())
                    : item.criterionName();

            String quotedEvidence = resolveQuotedEvidence(item, sectionDoc);
            String deductionReason = resolveDeductionReason(item, score, item.maxScore(), alreadyApplied);

            List<FeImprovementSuggestion> suggestions = buildFeSuggestions(
                    criterionId, categoryKey, item, rubricDef, sectionDoc, alreadyApplied
            );

            criteria.add(new FeGradingCriterion(
                    criterionId,
                    categoryKey,
                    item.criterionName(),
                    description,
                    item.maxScore(),
                    score,
                    deductionReason,
                    quotedEvidence,
                    suggestions
            ));
        }

        int totalScore = criteria.stream().mapToInt(FeGradingCriterion::score).sum();
        int maxTotalScore = criteria.stream().mapToInt(FeGradingCriterion::maxScore).sum();

        String summaryFeedback = buildSummaryFeedback(totalScore, maxTotalScore, evalResult.overallFeedback());

        return new FeGradingReport(
                makeId("grade"),
                Instant.now().toString(),
                totalScore,
                maxTotalScore,
                summaryFeedback,
                List.copyOf(criteria)
        );
    }

    // -------------------------------------------------------------------------
    // 4.7 POST /api/apply-improvement
    // -------------------------------------------------------------------------
    public FePsstDocument applyImprovement(ApplyImprovementRequest req) {
        if (req == null || req.document() == null || req.document().sections() == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DOCUMENT",
                    "개선 제안을 반영할 PSST 문서(document.sections)가 누락되었습니다.",
                    false,
                    List.of("유효한 PsstDocument 객체를 전달해 주세요.")
            );
        }
        if (req.suggestion() == null || !hasText(req.suggestion().targetSection())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SUGGESTION",
                    "개선 제안 객체 또는 대상 섹션(suggestion.targetSection)이 누락되었습니다.",
                    false,
                    List.of("targetSection 은 P, S1, S2, T 중 하나여야 합니다.")
            );
        }

        SectionCode targetCode = parseStrictSectionCode(req.suggestion().targetSection());
        FePsstDocument doc = req.document();
        FePsstSectionDoc targetSection = doc.sections().get(targetCode.name());
        if (targetSection == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "SECTION_NOT_FOUND",
                    "문서에서 대상 섹션(" + targetCode.name() + ")을 찾을 수 없습니다.",
                    false,
                    List.of("P, S1, S2, T 섹션이 모두 포함된 문서를 전달해 주세요.")
            );
        }

        FePsstSectionDoc updatedTarget = applyImprovementToSection(doc, targetSection, req.suggestion());
        return replaceOnlyTargetSection(doc, targetCode.name(), updatedTarget);
    }

    // -------------------------------------------------------------------------
    // 4.8 POST /api/edit-section
    // -------------------------------------------------------------------------
    public FePsstDocument editSection(EditSectionRequest req) {
        if (req == null || req.document() == null || req.document().sections() == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DOCUMENT",
                    "수정할 PSST 문서(document.sections)가 누락되었습니다.",
                    false,
                    List.of("유효한 PsstDocument 객체를 전달해 주세요.")
            );
        }
        if (!hasText(req.targetSection())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TARGET_SECTION",
                    "수정할 대상 섹션(targetSection)을 지정해 주세요.",
                    false,
                    List.of("P, S1, S2, T 중 하나를 선택해 주세요.")
            );
        }
        if (!hasText(req.instruction())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_INSTRUCTION",
                    "섹션 수정 요청 내용(instruction)을 입력해 주세요.",
                    false,
                    List.of("구체적인 수정 지시 문장을 입력해 주세요.")
            );
        }

        SectionCode targetCode = parseStrictSectionCode(req.targetSection());
        FePsstDocument doc = req.document();
        FePsstSectionDoc targetSection = doc.sections().get(targetCode.name());
        if (targetSection == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "SECTION_NOT_FOUND",
                    "문서에서 대상 섹션(" + targetCode.name() + ")을 찾을 수 없습니다.",
                    false,
                    List.of("P, S1, S2, T 섹션이 모두 포함된 문서를 전달해 주세요.")
            );
        }

        FePsstSectionDoc updatedTarget = editSectionWithInstruction(doc, targetSection, req.instruction().trim());
        return replaceOnlyTargetSection(doc, targetCode.name(), updatedTarget);
    }

    // =========================================================================
    // Helper & Mapping Methods
    // =========================================================================

    private List<FePsstSlot> convertApiSlotsToFeSlots(ApiDraftSource draftSource, String rawIdea) {
        if (draftSource == null || draftSource.slots() == null) {
            return List.of();
        }
        String ideaText = rawIdea != null ? rawIdea.trim() : "";
        List<FePsstSlot> result = new ArrayList<>();
        for (ApiSlot apiSlot : draftSource.slots()) {
            if (apiSlot == null || !hasText(apiSlot.id())) {
                continue;
            }
            PsstSlotSchema.SlotDefinition def = schemaRegistry.findSlot(apiSlot.id()).orElse(null);
            String category = def != null ? def.sectionCode().name() : "P";
            String label = def != null ? def.title() : apiSlot.id();
            String description = def != null ? def.description() : "";

            String value = "";
            String status;
            String reliability = null;
            if (apiSlot.value() != null) {
                status = "filled";
                if (apiSlot.value() instanceof ApiSlotValue.Idea ideaVal) {
                    value = ideaVal.text();
                } else if (apiSlot.value() instanceof ApiSlotValue.Answer ansVal) {
                    value = ansVal.text();
                } else if (apiSlot.value() instanceof ApiSlotValue.Estimate estVal) {
                    value = estVal.text();
                    reliability = "추정치";
                } else if (apiSlot.value() instanceof ApiSlotValue.Research) {
                    reliability = "출처 확인됨";
                }
            } else if (def != null && def.researchable()) {
                status = "needs_research";
            } else {
                status = "needs_question";
            }

            String questionPrompt = hasText(apiSlot.question())
                    ? apiSlot.question().trim()
                    : (def != null ? def.promptQuestion() : null);
            String researchQuery = (def != null && def.researchable())
                    ? buildDefaultSearchQuery(ideaText, def)
                    : null;

            result.add(new FePsstSlot(
                    apiSlot.id(),
                    category,
                    label,
                    description,
                    value,
                    status,
                    questionPrompt,
                    researchQuery,
                    List.of(),
                    reliability,
                    null
            ));
        }
        return List.copyOf(result);
    }

    private FePsstSlot toFeSlot(SlotItem slot, String now) {
        String status = switch (slot.status()) {
            case FILLED -> "filled";
            case NEEDS_RESEARCH -> "needs_research";
            case NEEDS_USER_INPUT -> "needs_question";
        };
        List<FeResearchSource> feSources = slot.citations() == null
                ? List.of()
                : slot.citations().stream().map(c -> toFeSource(c, now)).toList();

        String reliability = null;
        if ("filled".equals(status)) {
            if (slot.confidenceBadge() == ConfidenceBadge.VERIFIED_SOURCE) {
                reliability = "출처 확인됨";
            } else if (slot.confidenceBadge() == ConfidenceBadge.ESTIMATED) {
                reliability = "추정치";
            }
        }

        return new FePsstSlot(
                slot.slotId(),
                slot.sectionCode().name(),
                slot.title(),
                slot.description(),
                slot.content() != null ? slot.content() : "",
                status,
                slot.followUpQuestion(),
                slot.recommendedSearchQuery(),
                feSources,
                reliability,
                null
        );
    }

    private FeResearchSource toFeSource(SourceCitation c, String retrievedAt) {
        String badge = switch (c.badge()) {
            case VERIFIED_SOURCE -> "출처 확인됨";
            case ESTIMATED -> "추정치";
            case USER_INPUT_REQUIRED, USER_PROVIDED -> "사용자 입력 필요";
        };
        return new FeResearchSource(
                c.title(),
                c.url(),
                nonBlank(c.snippet(), c.domain()),
                badge,
                retrievedAt
        );
    }

    private PsstSlotSchema.SlotDefinition buildSyntheticSlotDef(FePsstSlot slot) {
        SectionCode sectionCode = parseSectionCode(slot.category(), SectionCode.P);
        String title = nonBlank(slot.label(), slot.id());
        List<String> pattern = hasText(slot.description()) ? List.of(slot.description().trim()) : List.of(title);
        return new PsstSlotSchema.SlotDefinition(
                slot.id(),
                sectionCode,
                title,
                true,
                true,
                pattern,
                List.of(),
                List.of(),
                slot.questionPrompt()
        );
    }

    private SlotItem toInternalSlot(FePsstSlot slot, int order) {
        SectionCode secCode = parseSectionCode(slot.category(), SectionCode.P);
        PsstSlotSchema.SlotDefinition def = schemaRegistry.findSlot(slot.id()).orElse(null);
        SlotStatus status = switch (slot.status()) {
            case "filled" -> SlotStatus.FILLED;
            case "needs_research" -> SlotStatus.NEEDS_RESEARCH;
            default -> SlotStatus.NEEDS_USER_INPUT;
        };
        ConfidenceBadge badge = parseFeReliabilityToBadge(slot.reliability(), status);
        List<SourceCitation> citations = new ArrayList<>();
        if (slot.sources() != null) {
            for (int i = 0; i < slot.sources().size(); i++) {
                FeResearchSource src = slot.sources().get(i);
                if (src == null || !hasText(src.url())) continue;
                String validUrl = hallucinationGuardService.sanitizeHttpUrl(src.url());
                if (validUrl != null) {
                    ConfidenceBadge srcBadge = "추정치".equals(src.badge())
                            ? ConfidenceBadge.ESTIMATED
                            : ConfidenceBadge.VERIFIED_SOURCE;
                    citations.add(SourceCitation.of(
                            "ref-" + (i + 1),
                            nonBlank(src.title(), hallucinationGuardService.extractDomain(validUrl)),
                            validUrl,
                            hallucinationGuardService.extractDomain(validUrl),
                            src.snippet(),
                            srcBadge
                    ));
                }
            }
        }
        List<String> writingPattern = def != null ? def.writingPattern()
                : (hasText(slot.description()) ? List.of(slot.description()) : List.of());
        List<String> expectedTables = def != null
                ? def.expectedTables().stream().map(PsstSlotSchema.ExpectedTable::name).toList()
                : List.of();
        boolean researchable = def != null ? def.researchable() : "needs_research".equals(slot.status());

        return new SlotItem(
                slot.id(),
                secCode,
                order,
                nonBlank(slot.label(), def != null ? def.title() : slot.id()),
                nonBlank(slot.description(), def != null ? def.description() : ""),
                def == null || def.required(),
                researchable,
                writingPattern,
                expectedTables,
                status,
                status.getKoreanLabel(),
                slot.value() != null ? slot.value() : "",
                badge,
                badge.getLabel(),
                nonBlank(slot.questionPrompt(), def != null ? def.followUpQuestion() : null),
                def != null ? def.inputPlaceholder() : null,
                slot.researchQuery(),
                citations,
                Instant.now().toString()
        );
    }

    private FePsstSlot resolveChatTargetSlot(List<FePsstSlot> slots, String activeSlotId, String userText) {
        if (hasText(activeSlotId)) {
            for (FePsstSlot s : slots) {
                if (activeSlotId.trim().equals(s.id())) {
                    return s;
                }
            }
        }
        for (FePsstSlot s : slots) {
            if ("needs_question".equals(s.status()) || "needs_user_input".equals(s.status())) {
                return s;
            }
        }
        String lower = userText.toLowerCase(Locale.ROOT);
        for (FePsstSlot s : slots) {
            if (hasText(s.label()) && lower.contains(s.label().toLowerCase(Locale.ROOT))) {
                return s;
            }
        }
        return slots.getFirst();
    }

    private String mergeUserReplyIntoSlotValue(String existingValue, String userText) {
        if (!hasText(existingValue) || existingValue.contains(MISSING_MARKER)) {
            return userText;
        }
        return existingValue.trim() + "\n- [추가 보완] " + userText;
    }

    private String refineChatSlotWithGeminiOrFallback(
            FePsstSlot target,
            List<FePsstSlot> allSlots,
            String userText,
            String fallbackMerged
    ) {
        try {
            List<SlotItem> internalSlots = new ArrayList<>(allSlots.size());
            for (int i = 0; i < allSlots.size(); i++) {
                internalSlots.add(toInternalSlot(allSlots.get(i), i + 1));
            }
            AiEngine.SlotChatUpdate update = aiEngineRouter.resolve().processSlotChat(
                    target.label() + " 보완",
                    internalSlots,
                    List.of(new ChatMessage("user", userText, target.id(), Instant.now().toString())),
                    userText,
                    target.id(),
                    schemaRegistry.getSlotSchema()
            );
            if (update != null && update.updatedValues() != null) {
                AiEngine.ExtractedSlotValue patched = update.updatedValues().get(target.id());
                if (patched != null && hasText(patched.content())) {
                    return patched.content().trim();
                }
            }
        } catch (Exception ex) {
            log.warn("Gemini chat-slot refinement failed for slot {}, using deterministic merge: {}",
                    target.id(), ex.getMessage());
        }
        return fallbackMerged;
    }

    private List<FePsstSlot> buildDefaultFeSlotsForSection(SectionCode code) {
        List<PsstSlotSchema.SlotDefinition> defs = schemaRegistry.getSlotsBySection(code);
        List<FePsstSlot> list = new ArrayList<>(defs.size());
        for (PsstSlotSchema.SlotDefinition def : defs) {
            list.add(new FePsstSlot(
                    def.id(),
                    code.name(),
                    def.title(),
                    def.description(),
                    "",
                    def.researchable() ? "needs_research" : "needs_question",
                    def.promptQuestion(),
                    null,
                    List.of(),
                    null,
                    null
            ));
        }
        return list;
    }

    private FePsstSectionDoc toFeSectionDoc(
            SectionCode code,
            String projectTitle,
            List<FePsstSlot> feSlots,
            PsstSection generated,
            String retrievedAt
    ) {
        List<String> missingSlotLabels = new ArrayList<>();
        List<String> bullets = new ArrayList<>();
        List<List<String>> tableRows = new ArrayList<>();
        List<FeResearchSource> sectionSources = new ArrayList<>();

        for (FePsstSlot slot : feSlots) {
            boolean hasVal = hasText(slot.value()) && !slot.value().trim().equals(MISSING_MARKER);
            if (slot.sources() != null) {
                sectionSources.addAll(slot.sources());
            }
            if (!hasVal) {
                missingSlotLabels.add(slot.label());
                bullets.add(String.format("%s: %s (%s 정보가 아직 입력되지 않았습니다)",
                        slot.label(), MISSING_MARKER, slot.label()));
                tableRows.add(List.of(slot.label(), MISSING_MARKER, MISSING_MARKER));
            } else {
                String cleanVal = slot.value().trim();
                String badgeSuffix = hasText(slot.reliability())
                        ? " [" + stripBrackets(slot.reliability()) + "]"
                        : "";
                bullets.add(slot.label() + ": " + cleanVal + badgeSuffix);
                tableRows.add(List.of(
                        slot.label(),
                        cleanVal,
                        hasText(slot.reliability()) ? stripBrackets(slot.reliability()) : "작성 완료"
                ));
            }
        }

        if (generated != null && generated.subsections() != null) {
            for (PsstSubsection sub : generated.subsections()) {
                if (sub == null) continue;
                if (sub.citations() != null) {
                    for (SourceCitation c : sub.citations()) {
                        sectionSources.add(toFeSource(c, retrievedAt));
                    }
                }
                if (sub.bullets() != null) {
                    for (String b : sub.bullets()) {
                        if (hasText(b) && !b.contains(MISSING_MARKER) && !bullets.contains(b.trim())) {
                            bullets.add(b.trim());
                        }
                    }
                }
            }
        }

        String defaultSummary = switch (code) {
            case P -> projectTitle + "이 해결하려는 핵심 현장 문제와 목표 시장 규모 및 진입 시점의 타당성을 정의합니다.";
            case S1 -> "문제를 해결하는 핵심 솔루션 메커니즘, 경쟁 대안 대비 차별성 및 MVP 실증 계획을 구체화합니다.";
            case S2 -> "지속 가능한 수익모델(BM), 초기 고객 확보(GTM) 채널 및 3개년 성장 로드맵을 제시합니다.";
            case T -> "과제를 완수할 대표자·팀원의 핵심 역량과 단기 사업비 집행·마일스톤 계획을 정리합니다.";
        };
        String summary = (generated != null && hasText(generated.summary()))
                ? generated.summary().trim()
                : defaultSummary;

        FePsstTable table = new FePsstTable(
                code.getShortTitle() + " 핵심 요약 표",
                List.of("세부 구성요소", "핵심 내용", "상태 / 근거"),
                tableRows
        );

        return new FePsstSectionDoc(
                code.name(),
                code.getDefaultTitle(),
                code.getShortTitle(),
                summary,
                bullets,
                table,
                missingSlotLabels,
                deduplicateFeSources(sectionSources)
        );
    }

    private PsstDocument toInternalDocument(FePsstDocument feDoc) {
        List<PsstSection> sections = new ArrayList<>(CANONICAL_SECTIONS.size());
        List<SourceCitation> allCitations = new ArrayList<>();
        List<String> missingMarkers = new ArrayList<>();

        for (SectionCode code : CANONICAL_SECTIONS) {
            FePsstSectionDoc sec = feDoc.sections().get(code.name());
            List<PsstSlotSchema.SlotDefinition> slotDefs = schemaRegistry.getSlotsBySection(code);

            if (sec == null) {
                List<PsstSubsection> emptySubs = slotDefs.stream()
                        .map(def -> new PsstSubsection(
                                def.id(),
                                def.id() + ". " + def.title(),
                                List.of(MISSING_MARKER + " " + def.title() + " 섹션이 비어 있습니다."),
                                List.of(),
                                List.of(),
                                List.of(def.id()),
                                List.of(ConfidenceBadge.USER_INPUT_REQUIRED),
                                List.of(),
                                true
                        ))
                        .toList();
                sections.add(new PsstSection(code, code.getDefaultTitle(), "", emptySubs, "", ""));
                continue;
            }

            List<SourceCitation> secCitations = new ArrayList<>();
            if (sec.sources() != null) {
                for (int i = 0; i < sec.sources().size(); i++) {
                    FeResearchSource s = sec.sources().get(i);
                    if (s == null || !hasText(s.url())) continue;
                    String validUrl = hallucinationGuardService.sanitizeHttpUrl(s.url());
                    if (validUrl != null) {
                        ConfidenceBadge badge = "추정치".equals(s.badge())
                                ? ConfidenceBadge.ESTIMATED
                                : ConfidenceBadge.VERIFIED_SOURCE;
                        secCitations.add(SourceCitation.of(
                                "sec-" + code.name() + "-" + (i + 1),
                                nonBlank(s.title(), hallucinationGuardService.extractDomain(validUrl)),
                                validUrl,
                                hallucinationGuardService.extractDomain(validUrl),
                                s.snippet(),
                                badge
                        ));
                    }
                }
            }
            allCitations.addAll(secCitations);

            List<DocumentTable> tables = new ArrayList<>();
            if (sec.table() != null && (!sec.table().headers().isEmpty() || !sec.table().rows().isEmpty())) {
                tables.add(new DocumentTable(sec.table().caption(), sec.table().headers(), sec.table().rows()));
            }

            List<String> paragraphs = hasText(sec.summary()) ? List.of(sec.summary().trim()) : List.of();
            List<String> bullets = sec.bullets() != null ? sec.bullets() : List.of();

            boolean sectionHasMissing = (sec.missingSlotLabels() != null && !sec.missingSlotLabels().isEmpty())
                    || bullets.stream().anyMatch(b -> b != null && b.contains(MISSING_MARKER))
                    || tables.stream().anyMatch(t -> t.rows().stream().flatMap(List::stream)
                    .anyMatch(cell -> cell != null && cell.contains(MISSING_MARKER)));

            List<PsstSubsection> subs = new ArrayList<>(slotDefs.size());
            for (int i = 0; i < slotDefs.size(); i++) {
                PsstSlotSchema.SlotDefinition def = slotDefs.get(i);
                boolean slotMissing = isSlotMissingInFeSection(def, sec, sectionHasMissing, i);
                if (slotMissing) {
                    missingMarkers.add("[" + code.name() + " / " + def.id() + "] " + def.title());
                }
                List<ConfidenceBadge> badges = new ArrayList<>();
                if (slotMissing) {
                    badges.add(ConfidenceBadge.USER_INPUT_REQUIRED);
                } else if (!secCitations.isEmpty()) {
                    badges.add(ConfidenceBadge.VERIFIED_SOURCE);
                } else {
                    badges.add(ConfidenceBadge.USER_PROVIDED);
                }

                subs.add(new PsstSubsection(
                        def.id(),
                        def.id() + ". " + def.title(),
                        i == 0 ? paragraphs : List.of(),
                        bullets,
                        i == 0 ? tables : List.of(),
                        List.of(def.id()),
                        badges,
                        secCitations,
                        slotMissing
                ));
            }

            sections.add(new PsstSection(
                    code,
                    nonBlank(sec.code(), code.getDefaultTitle()),
                    sec.summary(),
                    subs,
                    "",
                    ""
            ));
        }

        if (feDoc.references() != null) {
            for (int i = 0; i < feDoc.references().size(); i++) {
                FeResearchSource r = feDoc.references().get(i);
                if (r == null || !hasText(r.url())) continue;
                String validUrl = hallucinationGuardService.sanitizeHttpUrl(r.url());
                if (validUrl != null) {
                    ConfidenceBadge badge = "추정치".equals(r.badge())
                            ? ConfidenceBadge.ESTIMATED
                            : ConfidenceBadge.VERIFIED_SOURCE;
                    allCitations.add(SourceCitation.of(
                            "ref-" + (i + 1),
                            nonBlank(r.title(), hallucinationGuardService.extractDomain(validUrl)),
                            validUrl,
                            hallucinationGuardService.extractDomain(validUrl),
                            r.snippet(),
                            badge
                    ));
                }
            }
        }

        return new PsstDocument(
                "fe-doc",
                nonBlank(feDoc.projectTitle(), "PSST 사업계획서"),
                "정부지원사업 공통 PSST",
                1,
                nonBlank(feDoc.generatedAt(), Instant.now().toString()),
                List.of(),
                List.of(),
                sections,
                hallucinationGuardService.sanitizeAndDeduplicateCitations(allCitations),
                missingMarkers,
                ""
        );
    }

    private boolean isSlotMissingInFeSection(
            PsstSlotSchema.SlotDefinition def,
            FePsstSectionDoc sec,
            boolean sectionHasMissing,
            int slotIndex
    ) {
        if (!sectionHasMissing) {
            return false;
        }
        if (sec.missingSlotLabels() != null && !sec.missingSlotLabels().isEmpty()) {
            for (String missingLabel : sec.missingSlotLabels()) {
                if (hasText(missingLabel) && (def.title().contains(missingLabel) || missingLabel.contains(def.title()))) {
                    return true;
                }
            }
            if (slotIndex < sec.missingSlotLabels().size()) {
                return true;
            }
            return false;
        }
        return true;
    }

    private String resolveQuotedEvidence(CriterionEvaluation item, FePsstSectionDoc sectionDoc) {
        if (item.deductions() != null && !item.deductions().isEmpty()) {
            String rawQuote = item.deductions().getFirst().quote();
            if (hasText(rawQuote) && !rawQuote.startsWith("(해당 섹션 본문 근거")) {
                return truncate(rawQuote.trim(), 110);
            }
        }
        if (sectionDoc != null) {
            for (String bullet : sectionDoc.bullets()) {
                if (hasText(bullet) && bullet.contains(MISSING_MARKER)) {
                    return truncate(bullet.trim(), 110);
                }
            }
            if (!sectionDoc.bullets().isEmpty() && hasText(sectionDoc.bullets().getFirst())) {
                return truncate(sectionDoc.bullets().getFirst().trim(), 110);
            }
            if (hasText(sectionDoc.summary())) {
                return truncate(sectionDoc.summary().trim(), 110);
            }
        }
        return item.criterionName() + " 항목 관련 본문 근거 확인";
    }

    private String resolveDeductionReason(
            CriterionEvaluation item,
            int adjustedScore,
            int maxScore,
            boolean alreadyApplied
    ) {
        if (alreadyApplied) {
            return "개선 제안 내용이 반영되어 완성도가 높아졌으나, 파일럿 실측 데이터(전환율·유지율)를 추가하면 만점에 근접할 수 있습니다.";
        }
        if (adjustedScore >= maxScore) {
            return "주요 감점 요인이 해소되었습니다. 세부 정량 수치와 최신 출처만 최종 점검해 주세요.";
        }
        if (item.deductions() != null && !item.deductions().isEmpty()) {
            String reason = item.deductions().getFirst().reason();
            if (hasText(reason)) {
                return reason.trim();
            }
        }
        return item.criterionName() + " 항목의 정량 KPI 및 객관적 산출 근거를 보강하면 추가 득점이 가능합니다.";
    }

    private List<FeImprovementSuggestion> buildFeSuggestions(
            String criterionId,
            String categoryKey,
            CriterionEvaluation item,
            RubricSchema.CriterionView rubricDef,
            FePsstSectionDoc sectionDoc,
            boolean alreadyApplied
    ) {
        String primarySugId = "sug-" + criterionId;
        List<FeImprovementSuggestion> list = new ArrayList<>();

        if (item.suggestions() != null && !item.suggestions().isEmpty()) {
            for (int i = 0; i < item.suggestions().size(); i++) {
                ImprovementSuggestion s = item.suggestions().get(i);
                String sugId = i == 0 ? primarySugId : primarySugId + "-" + (i + 1);
                String targetSec = s.targetSectionCode() != null ? s.targetSectionCode().name() : categoryKey;
                String title = nonBlank(s.title(), item.criterionName() + " 정량 근거 보완");
                String rationale = nonBlank(s.description(), "정량 KPI와 실행 근거를 보강해 감점 요인을 해소합니다.");
                int gain = Math.max(1, s.expectedScoreGain());
                List<String> proposedBullets = buildProposedBullets(criterionId, title, rationale, s.actionPrompt(), rubricDef);
                String summaryNote = nonBlank(s.title(), item.criterionName() + " 기준 정량 근거 및 실행 계획 보강");

                list.add(new FeImprovementSuggestion(
                        sugId,
                        criterionId,
                        targetSec,
                        title,
                        rationale,
                        gain,
                        proposedBullets,
                        summaryNote,
                        alreadyApplied
                ));
            }
        }

        if (list.isEmpty()) {
            String title = item.criterionName() + " 근거 및 정량 지표 고도화";
            String rationale = (sectionDoc != null ? sectionDoc.code() : categoryKey)
                    + " 섹션에 핵심 KPI 산출 근거와 검증 데이터를 보강해 심사 신뢰도를 높입니다.";
            List<String> proposedBullets = buildProposedBullets(criterionId, title, rationale, rationale, rubricDef);
            list.add(new FeImprovementSuggestion(
                    primarySugId,
                    criterionId,
                    categoryKey,
                    title,
                    rationale,
                    Math.max(1, item.maxScore() - item.score()),
                    proposedBullets,
                    item.criterionName() + " 정량 KPI 및 근거 문안 보강",
                    alreadyApplied
            ));
        }

        return List.copyOf(list);
    }

    private List<String> buildProposedBullets(
            String criterionId,
            String title,
            String rationale,
            String actionPrompt,
            RubricSchema.CriterionView rubricDef
    ) {
        return switch (criterionId) {
            case "E-01" -> List.of(
                    "타깃 고객 페인포인트와 기대-현실 격차를 명확히 정의하고, 시장 규모(TAM·SAM·SOM) 산출 근거와 검증 가능한 시간·비용 절감 지표를 구조화해 주세요."
            );
            case "E-02" -> List.of(
                    "MVP 파일럿 검증 계획(대상 고객, 핵심 KPI, 측정 방식)과 지속 가능한 반복 구독 수익모델의 검증 로드맵을 구체화해 주세요."
            );
            case "E-03" -> List.of(
                    "경쟁 대안 대비 도입 방식·비용·연동성 중심의 구조적 비교 기준과 독자 데이터 축적 기반 기술적 진입장벽(Moat)을 명시해 주세요."
            );
            case "E-04" -> List.of(
                    "대표자 및 핵심 팀원의 직무별 역할(기획·개발·영업) 분담과 외부 도메인 자문·현장 PoC 실행 역량을 구체화해 주세요."
            );
            case "E-05" -> List.of(
                    "초기 GTM 제휴 채널과 고객 획득·유지 기반의 단위 경제성 구조, 데이터 자산화 연계 반복 수익 다변화 전략을 보강해 주세요."
            );
            case "E-06" -> List.of(
                    "단기 지원금의 항목별 집행 기준(개발·검증·마케팅)과 연계 산출물 및 중장기 후속 투자 조달 로드맵을 정합적으로 작성해 주세요."
            );
            case "E-07" -> List.of(
                    "중장기 정량 KPI(도입 고객 수·유지율·핵심 성과 지표)의 산출 근거와 주기적 지표 모니터링·관리 체계를 수립해 주세요."
            );
            case "E-08" -> List.of(
                    "초기 거점 시장 실증 이후 인접 업종으로 수평 확장하기 위한 공통 엔진 및 도메인 템플릿 구조 기반 스케일업 전략을 명시해 주세요."
            );
            default -> {
                String checkpoint = (rubricDef != null && !rubricDef.checkpoints().isEmpty())
                        ? rubricDef.checkpoints().getFirst()
                        : title;
                String base = hasText(actionPrompt) ? actionPrompt.trim() : rationale;
                yield List.of(checkpoint + " — " + base);
            }
        };
    }

    private FePsstSectionDoc applyImprovementToSection(
            FePsstDocument doc,
            FePsstSectionDoc targetSection,
            FeImprovementSuggestion suggestion
    ) {
        if ("gemini".equals(aiEngineRouter.activeMode())) {
            try {
                FePsstSectionDoc geminiEdited = refineSectionWithGemini(
                        doc,
                        targetSection,
                        String.format(
                                "개선 제안 '%s'(%s)을 대상 섹션에 반영하고, '%s' 표시가 있는 미입력 항목을 제안 내용(%s)으로 구체화하세요.",
                                suggestion.title(),
                                suggestion.rationale(),
                                MISSING_MARKER,
                                String.join(" / ", suggestion.proposedBullets())
                        ),
                        suggestion.proposedSummaryNote()
                );
                if (geminiEdited != null) {
                    return geminiEdited;
                }
            } catch (Exception ex) {
                log.warn("Gemini apply-improvement failed for section {}, falling back to deterministic update: {}",
                        targetSection.key(), ex.getMessage());
            }
        }

        String primaryProposed = suggestion.proposedBullets().getFirst();
        List<String> updatedBullets = new ArrayList<>();
        for (String bullet : targetSection.bullets()) {
            if (bullet != null && bullet.contains(MISSING_MARKER)) {
                String prefix = bullet.contains(":") ? bullet.substring(0, bullet.indexOf(':')).trim() : "";
                String replacement = hasText(prefix) ? prefix + ": " + primaryProposed : primaryProposed;
                updatedBullets.add(replacement);
            } else if (hasText(bullet)) {
                updatedBullets.add(bullet);
            }
        }
        for (String proposed : suggestion.proposedBullets()) {
            if (hasText(proposed) && !updatedBullets.contains(proposed)) {
                updatedBullets.add(proposed);
            }
        }

        FePsstTable existingTable = targetSection.table();
        List<List<String>> updatedRows = new ArrayList<>();
        for (List<String> row : existingTable.rows()) {
            if (row == null) continue;
            if (row.size() >= 2 && MISSING_MARKER.equals(row.get(1))) {
                List<String> nextRow = new ArrayList<>(row);
                nextRow.set(1, primaryProposed);
                if (nextRow.size() >= 3) {
                    nextRow.set(2, "AI 개선 반영됨");
                }
                updatedRows.add(List.copyOf(nextRow));
            } else {
                updatedRows.add(row.stream()
                        .map(cell -> cell != null && cell.contains(MISSING_MARKER) ? primaryProposed : cell)
                        .toList());
            }
        }

        String summaryNote = nonBlank(suggestion.proposedSummaryNote(), suggestion.title());
        String updatedSummary = targetSection.summary().contains(summaryNote)
                ? targetSection.summary()
                : (hasText(targetSection.summary())
                ? targetSection.summary() + " (" + summaryNote + ")"
                : summaryNote);

        List<String> remainingMissing = List.of();

        return new FePsstSectionDoc(
                targetSection.key(),
                targetSection.code(),
                targetSection.title(),
                updatedSummary,
                updatedBullets,
                new FePsstTable(existingTable.caption(), existingTable.headers(), updatedRows),
                remainingMissing,
                targetSection.sources()
        );
    }

    private FePsstSectionDoc editSectionWithInstruction(
            FePsstDocument doc,
            FePsstSectionDoc targetSection,
            String instruction
    ) {
        if ("gemini".equals(aiEngineRouter.activeMode())) {
            try {
                FePsstSectionDoc geminiEdited = refineSectionWithGemini(doc, targetSection, instruction, null);
                if (geminiEdited != null) {
                    return geminiEdited;
                }
            } catch (Exception ex) {
                log.warn("Gemini edit-section failed for section {}, falling back to deterministic update: {}",
                        targetSection.key(), ex.getMessage());
            }
        }

        List<String> updatedBullets = new ArrayList<>(targetSection.bullets());
        updatedBullets.add("사용자 수정 요청 반영(근거 확인 전): " + instruction);

        FePsstTable existingTable = targetSection.table();
        List<String> headers = existingTable.headers().isEmpty()
                ? List.of("세부 구성요소", "핵심 내용", "상태 / 근거")
                : existingTable.headers();
        List<List<String>> updatedRows = new ArrayList<>(existingTable.rows());
        if (headers.size() >= 3) {
            updatedRows.add(List.of("추가 보강 사항", instruction, "사용자 수정 요청 반영(근거 확인 전)"));
        } else if (headers.size() == 2) {
            updatedRows.add(List.of("추가 보강 사항", instruction));
        } else {
            updatedRows.add(List.of(instruction));
        }

        return new FePsstSectionDoc(
                targetSection.key(),
                targetSection.code(),
                targetSection.title(),
                targetSection.summary(),
                updatedBullets,
                new FePsstTable(
                        nonBlank(existingTable.caption(), targetSection.title() + " 핵심 요약 표"),
                        headers,
                        updatedRows
                ),
                targetSection.missingSlotLabels(),
                targetSection.sources()
        );
    }

    private FePsstSectionDoc refineSectionWithGemini(
            FePsstDocument doc,
            FePsstSectionDoc targetSection,
            String instruction,
            String summaryNote
    ) {
        String model = appProperties.getAi().getGemini().getModel();
        String systemPrompt = """
                당신은 한국 정부지원사업 PSST 사업계획서 전문 컨설턴트입니다.
                지정된 단일 PSST 섹션만 사용자의 수정 지시에 맞춰 보완하세요.
                문서에 없는 외부 통계 수치를 지어내지 말고, 정량 목표·계획 수치는 [추정치]로 표시하세요.
                반드시 아래 JSON 형식으로만 응답하세요:
                {
                  "summary": "갱신된 섹션 요약 문장",
                  "bullets": ["개조식 핵심 항목 1", "개조식 핵심 항목 2"],
                  "tableRows": [["구성요소", "핵심 내용", "상태 / 근거"]]
                }
                """;
        String userPrompt = String.format(
                "과제명: %s\n대상 섹션: %s (%s)\n현재 요약: %s\n현재 불릿:\n- %s\n\n수정 지시:\n%s",
                doc.projectTitle(),
                targetSection.code(),
                targetSection.key(),
                targetSection.summary(),
                String.join("\n- ", targetSection.bullets()),
                instruction
        );

        JsonNode root = geminiApiClient.generateJson(
                model, systemPrompt, userPrompt, appProperties.getAi().getGemini().getGenerationTemperature()
        );

        String nextSummary = nonBlank(root.path("summary").asText(""), targetSection.summary());
        if (hasText(summaryNote) && !nextSummary.contains(summaryNote)) {
            nextSummary = nextSummary + " (" + summaryNote + ")";
        }

        List<String> nextBullets = new ArrayList<>();
        JsonNode bulletsNode = root.path("bullets");
        if (bulletsNode.isArray()) {
            for (JsonNode b : bulletsNode) {
                String val = b.asText("").trim();
                if (hasText(val)) {
                    nextBullets.add(val);
                }
            }
        }
        if (nextBullets.isEmpty()) {
            nextBullets.addAll(targetSection.bullets());
            nextBullets.add("보완 반영: " + instruction);
        }

        List<List<String>> nextRows = new ArrayList<>();
        JsonNode rowsNode = root.path("tableRows");
        if (rowsNode.isArray()) {
            for (JsonNode r : rowsNode) {
                if (!r.isArray()) continue;
                List<String> cells = new ArrayList<>();
                for (JsonNode c : r) {
                    cells.add(c.asText(""));
                }
                if (!cells.isEmpty()) {
                    nextRows.add(List.copyOf(cells));
                }
            }
        }
        if (nextRows.isEmpty()) {
            nextRows.addAll(targetSection.table().rows());
        }

        List<String> remainingMissing = nextBullets.stream().noneMatch(b -> b.contains(MISSING_MARKER))
                ? List.of()
                : targetSection.missingSlotLabels();

        return new FePsstSectionDoc(
                targetSection.key(),
                targetSection.code(),
                targetSection.title(),
                nextSummary,
                nextBullets,
                new FePsstTable(targetSection.table().caption(), targetSection.table().headers(), nextRows),
                remainingMissing,
                targetSection.sources()
        );
    }

    private FePsstDocument replaceOnlyTargetSection(
            FePsstDocument doc,
            String targetKey,
            FePsstSectionDoc updatedTarget
    ) {
        Map<String, FePsstSectionDoc> nextSections = new LinkedHashMap<>();
        for (SectionCode code : CANONICAL_SECTIONS) {
            String key = code.name();
            if (key.equals(targetKey)) {
                nextSections.put(key, updatedTarget);
            } else {
                FePsstSectionDoc untouched = doc.sections().get(key);
                if (untouched != null) {
                    nextSections.put(key, untouched);
                }
            }
        }
        return new FePsstDocument(
                doc.projectTitle(),
                doc.oneLineSummary(),
                doc.generatedAt(),
                nextSections,
                doc.references()
        );
    }

    private String buildSummaryFeedback(int totalScore, int maxTotalScore, String fallback) {
        if (totalScore >= 85) {
            return String.format(
                    "총 %d/%d점으로 심사 기준의 핵심 요건을 고르게 충족한 우수 초안입니다. 세부 수치의 최신 출처만 최종 점검하면 제출 가능한 수준입니다.",
                    totalScore, maxTotalScore
            );
        }
        if (totalScore >= 70) {
            return String.format(
                    "총 %d/%d점으로 핵심 문제와 솔루션 방향은 명확하나, 빈칸 슬롯 보완 및 정량 KPI·수익성 근거를 보강하면 점수를 크게 끌어올릴 수 있습니다.",
                    totalScore, maxTotalScore
            );
        }
        return hasText(fallback)
                ? fallback
                : String.format("총 %d/%d점입니다. 미입력 슬롯과 정량 근거 부족 항목을 원클릭 개선 카드로 보완해 보세요.", totalScore, maxTotalScore);
    }

    private Set<String> normalizeAppliedIds(List<String> rawIds) {
        Set<String> set = new LinkedHashSet<>();
        if (rawIds != null) {
            for (String id : rawIds) {
                if (hasText(id)) {
                    set.add(id.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return set;
    }

    private List<FeResearchSource> deduplicateFeSources(List<FeResearchSource> raw) {
        Map<String, FeResearchSource> byUrl = new LinkedHashMap<>();
        for (FeResearchSource src : raw) {
            if (src == null || !hasText(src.url())) continue;
            byUrl.putIfAbsent(src.url().trim(), src);
        }
        return List.copyOf(byUrl.values());
    }

    private ConfidenceBadge parseFeReliabilityToBadge(String reliability, SlotStatus status) {
        if (reliability != null) {
            if (reliability.contains("출처 확인됨")) return ConfidenceBadge.VERIFIED_SOURCE;
            if (reliability.contains("추정치")) return ConfidenceBadge.ESTIMATED;
            if (reliability.contains("사용자 입력 필요")) return ConfidenceBadge.USER_INPUT_REQUIRED;
        }
        return status == SlotStatus.FILLED ? ConfidenceBadge.USER_PROVIDED : ConfidenceBadge.USER_INPUT_REQUIRED;
    }

    private SectionCode parseSectionCode(String raw, SectionCode fallback) {
        if (!hasText(raw)) {
            return fallback;
        }
        try {
            return SectionCode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private SectionCode parseStrictSectionCode(String raw) {
        if (!hasText(raw)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TARGET_SECTION",
                    "대상 섹션은 P, S1, S2, T 중 하나여야 합니다.",
                    false,
                    List.of("P, S1, S2, T 중 하나를 지정해 주세요.")
            );
        }
        try {
            return SectionCode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TARGET_SECTION",
                    "유효하지 않은 PSST 섹션 키입니다: " + raw,
                    false,
                    List.of("P, S1, S2, T 중 하나를 지정해 주세요.")
            );
        }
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

    private String deriveDefaultTitle(String idea) {
        if (!hasText(idea)) {
            return "신규 창업 아이디어 PSST 사업계획서";
        }
        String cleaned = idea.trim().replaceAll("\\s+", " ");
        return cleaned.length() <= 38 ? cleaned : cleaned.substring(0, 38) + "...";
    }

    private String categoryShortLabel(String category) {
        return switch (category == null ? "" : category.toUpperCase(Locale.ROOT)) {
            case "P" -> "문제인식";
            case "S1" -> "실현가능성";
            case "S2" -> "성장전략";
            case "T" -> "팀구성";
            default -> "PSST";
        };
    }

    private boolean isCleanUserValue(String val) {
        return hasText(val) && !val.contains(MISSING_MARKER);
    }

    private String stripBrackets(String s) {
        if (s == null) return "";
        return s.replace("[", "").replace("]", "").trim();
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() <= maxLen ? t : t.substring(0, maxLen) + "...";
    }

    private long elapsedMillis(long startNanos) {
        return Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
    }

    private String makeId(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private String nonBlank(String s, String fallback) {
        return hasText(s) ? s.trim() : fallback;
    }
}
