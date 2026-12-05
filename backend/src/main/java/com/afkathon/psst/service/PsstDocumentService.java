package com.afkathon.psst.service;

import com.afkathon.psst.dto.ChatImproveRequest;
import com.afkathon.psst.dto.ImproveResponse;
import com.afkathon.psst.dto.OneClickImproveRequest;
import com.afkathon.psst.dto.PsstGenerateRequest;
import com.afkathon.psst.dto.PsstGenerateResponse;
import com.afkathon.psst.exception.AiProviderException;
import com.afkathon.psst.exception.ApiException;
import com.afkathon.psst.model.ChatMessage;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.DocumentTable;
import com.afkathon.psst.model.EvaluationResult;
import com.afkathon.psst.model.ExecutiveSummaryItem;
import com.afkathon.psst.model.ImprovementSuggestion;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.PsstSubsection;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SlotStatus;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.SchemaRegistry;
import com.afkathon.psst.service.ai.AiEngine;
import com.afkathon.psst.service.ai.AiEngineRouter;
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
import java.util.function.Consumer;

@Service
public class PsstDocumentService {

    private static final List<SectionCode> CANONICAL_SECTION_ORDER = List.of(
            SectionCode.P, SectionCode.S1, SectionCode.S2, SectionCode.T
    );

    private final SchemaRegistry schemaRegistry;
    private final AiEngineRouter aiEngineRouter;
    private final MarkdownRendererService markdownRendererService;
    private final HallucinationGuardService hallucinationGuardService;
    private final EvaluationService evaluationService;
    private final ExecutorService aiTaskExecutor;

    public PsstDocumentService(
            SchemaRegistry schemaRegistry,
            AiEngineRouter aiEngineRouter,
            MarkdownRendererService markdownRendererService,
            HallucinationGuardService hallucinationGuardService,
            EvaluationService evaluationService,
            @Qualifier("aiTaskExecutor") ExecutorService aiTaskExecutor
    ) {
        this.schemaRegistry = schemaRegistry;
        this.aiEngineRouter = aiEngineRouter;
        this.markdownRendererService = markdownRendererService;
        this.hallucinationGuardService = hallucinationGuardService;
        this.evaluationService = evaluationService;
        this.aiTaskExecutor = aiTaskExecutor;
    }

    public PsstGenerateResponse generateDocument(PsstGenerateRequest request) {
        return generateDocument(request, null);
    }

    public PsstGenerateResponse generateDocument(
            PsstGenerateRequest request,
            Consumer<PsstSection> onSectionReady
    ) {
        long startNanos = System.nanoTime();
        PsstSlotSchema schema = schemaRegistry.getSlotSchema();
        AiEngine engine = aiEngineRouter.resolve();

        String projectTitle = hasText(request.projectTitle())
                ? request.projectTitle().trim()
                : deriveDefaultProjectTitle(request.idea());
        String targetProgram = hasText(request.targetProgram())
                ? request.targetProgram().trim()
                : "정부지원사업 공통 PSST";

        Map<SectionCode, List<SlotItem>> slotsBySection = partitionSlotsBySection(request.slots());
        Object callbackLock = new Object();

        Map<SectionCode, CompletableFuture<PsstSection>> futureMap = new LinkedHashMap<>();
        for (SectionCode code : CANONICAL_SECTION_ORDER) {
            List<SlotItem> sectionSlots = slotsBySection.getOrDefault(code, List.of());
            CompletableFuture<PsstSection> future = CompletableFuture.supplyAsync(() -> {
                PsstSection rawSection = engine.generateSection(
                        code,
                        projectTitle,
                        targetProgram,
                        request.idea(),
                        sectionSlots,
                        schema
                );
                PsstSection normalized = normalizeGeneratedSection(code, rawSection, sectionSlots);
                if (onSectionReady != null) {
                    synchronized (callbackLock) {
                        onSectionReady.accept(normalized);
                    }
                }
                return normalized;
            }, aiTaskExecutor);
            futureMap.put(code, future);
        }

        try {
            CompletableFuture.allOf(futureMap.values().toArray(CompletableFuture[]::new)).join();
        } catch (CompletionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof ApiException apiEx) {
                throw apiEx;
            }
            throw new AiProviderException(
                    "PSST_GENERATION_FAILED",
                    "PSST 사업계획서 섹션 생성 중 오류가 발생했습니다. 다시 시도해 주세요.",
                    true,
                    cause != null ? cause : ex
            );
        }

        List<PsstSection> orderedSections = CANONICAL_SECTION_ORDER.stream()
                .map(code -> futureMap.get(code).join())
                .toList();

        List<SourceCitation> allCitations = collectAllCitations(request.slots(), orderedSections, request.extraCitations());
        List<String> missingInputMarkers = extractMissingInputMarkers(orderedSections);
        List<ExecutiveSummaryItem> executiveSummary = buildExecutiveSummary(
                projectTitle, targetProgram, orderedSections, slotsBySection
        );
        List<String> tableOfContents = buildTableOfContents(orderedSections);

        String docId = "doc-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String now = Instant.now().toString();

        PsstDocument draftDoc = new PsstDocument(
                docId,
                projectTitle,
                targetProgram,
                1,
                now,
                executiveSummary,
                tableOfContents,
                orderedSections,
                allCitations,
                missingInputMarkers,
                ""
        );
        String fullMarkdown = markdownRendererService.renderFullMarkdown(draftDoc);
        PsstDocument finalDoc = new PsstDocument(
                draftDoc.documentId(),
                draftDoc.projectTitle(),
                draftDoc.targetProgram(),
                draftDoc.version(),
                draftDoc.generatedAt(),
                draftDoc.executiveSummary(),
                draftDoc.tableOfContents(),
                draftDoc.sections(),
                draftDoc.references(),
                draftDoc.missingInputMarkers(),
                fullMarkdown
        );

        int missingSlotCount = (int) slotsBySection.values().stream()
                .flatMap(List::stream)
                .filter(s -> s.status() != SlotStatus.FILLED)
                .count();

        long elapsedMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
        return new PsstGenerateResponse(finalDoc, engine.providerName(), missingSlotCount, elapsedMs);
    }

    public ImproveResponse applyOneClickImprovement(OneClickImproveRequest request) {
        long startNanos = System.nanoTime();
        PsstDocument doc = request.document();
        ImprovementSuggestion suggestion = request.suggestion();
        SectionCode targetCode = suggestion.targetSectionCode();
        if (targetCode == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "MISSING_TARGET_SECTION",
                    "개선 제안에 대상 PSST 섹션 코드가 지정되어 있지 않습니다.",
                    false,
                    List.of()
            );
        }

        String instruction = hasText(suggestion.actionPrompt())
                ? suggestion.actionPrompt().trim()
                : nonBlank(suggestion.description(), suggestion.title());
        String suggestionContext = String.format(
                "[평가항목 %s] %s | 대상 하위항목: %s | 개선목표: %s",
                nonBlank(suggestion.criterionId(), "-"),
                nonBlank(suggestion.title(), "감점 보완"),
                nonBlank(suggestion.targetSubsectionId(), targetCode.name()),
                nonBlank(suggestion.description(), "")
        );

        ImproveResponse response = executeTargetedImprovement(
                doc,
                targetCode,
                suggestion.suggestionId(),
                instruction,
                suggestionContext,
                List.of(),
                request.previousEvaluation(),
                request.shouldAutoRescore(),
                startNanos
        );
        return response;
    }

    public ImproveResponse applyChatImprovement(ChatImproveRequest request) {
        long startNanos = System.nanoTime();
        PsstDocument doc = request.document();
        SectionCode targetCode = request.targetSectionCode() != null
                ? request.targetSectionCode()
                : inferTargetSectionFromInstruction(request.instruction());

        List<ChatMessage> history = request.chatHistory() != null ? request.chatHistory() : List.of();
        return executeTargetedImprovement(
                doc,
                targetCode,
                null,
                request.instruction().trim(),
                "사용자 채팅 기반 부분 수정 요청",
                history,
                request.previousEvaluation(),
                request.shouldAutoRescore(),
                startNanos
        );
    }

    private ImproveResponse executeTargetedImprovement(
            PsstDocument doc,
            SectionCode targetCode,
            String appliedSuggestionId,
            String instruction,
            String suggestionContext,
            List<ChatMessage> chatHistory,
            EvaluationResult previousEvaluation,
            boolean autoRescore,
            long startNanos
    ) {
        PsstSection previousSection = doc.sections().stream()
                .filter(s -> s != null && s.sectionCode() == targetCode)
                .findFirst()
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "SECTION_NOT_FOUND",
                        "문서에서 수정 대상 섹션(" + targetCode.name() + ")을 찾을 수 없습니다.",
                        false,
                        List.of("유효한 PSST 문서(P, S1, S2, T)를 전달해 주세요.")
                ));

        AiEngine engine = aiEngineRouter.resolve();
        AiEngine.SectionImprovementDraft draft = engine.improveSection(
                doc,
                targetCode,
                instruction,
                suggestionContext,
                chatHistory
        );

        PsstSection rawUpdated = draft.updatedSection();
        PsstSection normalizedUpdated = renderSectionWithTextFormats(new PsstSection(
                targetCode,
                nonBlank(rawUpdated.sectionTitle(), previousSection.sectionTitle()),
                nonBlank(rawUpdated.summary(), previousSection.summary()),
                normalizeSubsections(rawUpdated.subsections(), previousSection.subsections()),
                "",
                ""
        ));

        // 대상 섹션 1개만 교체하고 나머지 3개 섹션은 원본 인스턴스 그대로(byte-for-byte) 유지
        List<PsstSection> updatedSections = new ArrayList<>(doc.sections().size());
        for (PsstSection existing : doc.sections()) {
            if (existing != null && existing.sectionCode() == targetCode) {
                updatedSections.add(normalizedUpdated);
            } else {
                updatedSections.add(existing);
            }
        }

        List<SourceCitation> updatedRefs = collectAllCitations(List.of(), updatedSections, doc.references());
        List<String> updatedMarkers = extractMissingInputMarkers(updatedSections);
        List<String> updatedToc = buildTableOfContents(updatedSections);

        PsstDocument tempDoc = new PsstDocument(
                hasText(doc.documentId()) ? doc.documentId() : "doc-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8),
                doc.projectTitle(),
                doc.targetProgram(),
                Math.max(1, doc.version()) + 1,
                Instant.now().toString(),
                doc.executiveSummary(),
                updatedToc,
                updatedSections,
                updatedRefs,
                updatedMarkers,
                ""
        );
        String fullMarkdown = markdownRendererService.renderFullMarkdown(tempDoc);
        PsstDocument updatedDoc = new PsstDocument(
                tempDoc.documentId(),
                tempDoc.projectTitle(),
                tempDoc.targetProgram(),
                tempDoc.version(),
                tempDoc.generatedAt(),
                tempDoc.executiveSummary(),
                tempDoc.tableOfContents(),
                tempDoc.sections(),
                tempDoc.references(),
                tempDoc.missingInputMarkers(),
                fullMarkdown
        );

        EvaluationResult reEvaluation = autoRescore
                ? evaluationService.evaluateInternal(updatedDoc, previousEvaluation)
                : null;

        long elapsedMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
        return new ImproveResponse(
                targetCode,
                appliedSuggestionId,
                nonBlank(draft.assistantMessage(), normalizedUpdated.sectionTitle() + " 섹션이 수정되었습니다."),
                nonBlank(draft.changeSummary(), "대상 섹션의 내용을 보완했습니다."),
                previousSection,
                normalizedUpdated,
                updatedDoc,
                reEvaluation,
                elapsedMs
        );
    }

    private Map<SectionCode, List<SlotItem>> partitionSlotsBySection(List<SlotItem> inputSlots) {
        Map<String, SlotItem> slotById = new LinkedHashMap<>();
        if (inputSlots != null) {
            for (SlotItem slot : inputSlots) {
                if (slot != null && hasText(slot.slotId())) {
                    slotById.put(slot.slotId(), slot);
                }
            }
        }

        Map<SectionCode, List<SlotItem>> partitioned = new LinkedHashMap<>();
        int order = 1;
        for (SectionCode code : CANONICAL_SECTION_ORDER) {
            List<PsstSlotSchema.SlotDefinition> defs = schemaRegistry.getSlotsBySection(code);
            List<SlotItem> secSlots = new ArrayList<>(defs.size());
            for (PsstSlotSchema.SlotDefinition def : defs) {
                SlotItem provided = slotById.get(def.id());
                if (provided != null) {
                    secSlots.add(provided);
                } else {
                    secSlots.add(createMissingSlotFallback(def, order));
                }
                order++;
            }
            partitioned.put(code, secSlots);
        }
        return partitioned;
    }

    private SlotItem createMissingSlotFallback(PsstSlotSchema.SlotDefinition def, int order) {
        SlotStatus status = def.researchable() ? SlotStatus.NEEDS_RESEARCH : SlotStatus.NEEDS_USER_INPUT;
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
                "",
                ConfidenceBadge.USER_INPUT_REQUIRED,
                ConfidenceBadge.USER_INPUT_REQUIRED.getLabel(),
                def.followUpQuestion(),
                def.inputPlaceholder(),
                null,
                List.of(),
                Instant.now().toString()
        );
    }

    private PsstSection normalizeGeneratedSection(
            SectionCode sectionCode,
            PsstSection rawSection,
            List<SlotItem> sectionSlots
    ) {
        String sectionTitle = (rawSection != null && hasText(rawSection.sectionTitle()))
                ? rawSection.sectionTitle().trim()
                : sectionCode.getDefaultTitle();
        String summary = (rawSection != null && hasText(rawSection.summary()))
                ? rawSection.summary().trim()
                : sectionCode.getShortTitle() + " 섹션의 핵심 추진 내용입니다.";

        Map<String, SlotItem> slotById = new LinkedHashMap<>();
        for (SlotItem slot : sectionSlots) {
            slotById.put(slot.slotId(), slot);
        }

        List<PsstSubsection> rawSubs = (rawSection != null && rawSection.subsections() != null)
                ? rawSection.subsections()
                : List.of();

        List<PsstSubsection> normalizedSubs = new ArrayList<>();
        Set<String> coveredSlotIds = new LinkedHashSet<>();

        for (PsstSubsection sub : rawSubs) {
            if (sub == null) {
                continue;
            }
            coveredSlotIds.addAll(sub.sourceSlotIds());
            if (hasText(sub.subsectionId())) {
                coveredSlotIds.add(sub.subsectionId());
            }

            List<SourceCitation> citations = new ArrayList<>(sub.citations());
            List<ConfidenceBadge> badges = new ArrayList<>(sub.confidenceBadges());
            boolean linkedSlotMissing = false;

            for (String sid : sub.sourceSlotIds()) {
                SlotItem slot = slotById.get(sid);
                if (slot != null) {
                    citations.addAll(slot.citations());
                    if (slot.confidenceBadge() != null && !badges.contains(slot.confidenceBadge())) {
                        badges.add(slot.confidenceBadge());
                    }
                    if (isSlotMissing(slot)) {
                        linkedSlotMissing = true;
                    }
                }
            }

            List<String> paragraphs = new ArrayList<>(sub.paragraphs());
            boolean textHasMissing = containsMissingInSubsection(sub);
            if (linkedSlotMissing && !textHasMissing) {
                paragraphs.add(HallucinationGuardService.USER_INPUT_PLACEHOLDER
                        + " 미입력 세부 항목이 포함되어 있어 추가 보완이 필요합니다.");
                textHasMissing = true;
            }
            if (textHasMissing && !badges.contains(ConfidenceBadge.USER_INPUT_REQUIRED)) {
                badges.add(ConfidenceBadge.USER_INPUT_REQUIRED);
            }

            normalizedSubs.add(new PsstSubsection(
                    sub.subsectionId(),
                    sub.title(),
                    paragraphs,
                    sub.bullets(),
                    sub.tables(),
                    sub.sourceSlotIds(),
                    badges,
                    hallucinationGuardService.sanitizeAndDeduplicateCitations(citations),
                    sub.hasMissingInputs() || textHasMissing
            ));
        }

        // FR-004 Rule: AI가 일부 슬롯을 누락했거나 미입력 슬롯이 빠진 경우 [사용자 입력 필요] 섹션 보충
        for (SlotItem slot : sectionSlots) {
            if (!coveredSlotIds.contains(slot.slotId())) {
                normalizedSubs.add(buildFallbackSubsectionForSlot(slot));
            }
        }

        return renderSectionWithTextFormats(new PsstSection(
                sectionCode,
                sectionTitle,
                summary,
                normalizedSubs,
                "",
                ""
        ));
    }

    private PsstSubsection buildFallbackSubsectionForSlot(SlotItem slot) {
        boolean missing = isSlotMissing(slot);
        List<String> paragraphs = new ArrayList<>();
        List<String> bullets = new ArrayList<>();
        List<ConfidenceBadge> badges = new ArrayList<>();

        if (missing) {
            badges.add(ConfidenceBadge.USER_INPUT_REQUIRED);
            paragraphs.add(HallucinationGuardService.USER_INPUT_PLACEHOLDER + " '" + slot.title()
                    + "' 항목의 근거가 아직 입력되지 않았습니다.");
            if (hasText(slot.followUpQuestion())) {
                bullets.add(HallucinationGuardService.USER_INPUT_PLACEHOLDER + " 보완 질문: " + slot.followUpQuestion());
            }
        } else {
            ConfidenceBadge badge = slot.confidenceBadge() != null ? slot.confidenceBadge() : ConfidenceBadge.USER_PROVIDED;
            badges.add(badge);
            paragraphs.add(slot.content().trim());
        }

        return new PsstSubsection(
                slot.slotId(),
                slot.slotId() + ". " + slot.title(),
                paragraphs,
                bullets,
                List.of(),
                List.of(slot.slotId()),
                badges,
                hallucinationGuardService.sanitizeAndDeduplicateCitations(slot.citations()),
                missing || paragraphs.stream().anyMatch(p -> p.contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER))
        );
    }

    private List<PsstSubsection> normalizeSubsections(
            List<PsstSubsection> updatedSubs,
            List<PsstSubsection> previousSubs
    ) {
        if (updatedSubs == null || updatedSubs.isEmpty()) {
            return previousSubs != null ? previousSubs : List.of();
        }
        Map<String, PsstSubsection> prevById = new LinkedHashMap<>();
        if (previousSubs != null) {
            for (PsstSubsection p : previousSubs) {
                if (p != null && hasText(p.subsectionId())) {
                    prevById.put(p.subsectionId(), p);
                }
            }
        }
        List<PsstSubsection> result = new ArrayList<>();
        for (int i = 0; i < updatedSubs.size(); i++) {
            PsstSubsection sub = updatedSubs.get(i);
            if (sub == null) {
                continue;
            }
            PsstSubsection prev = hasText(sub.subsectionId()) && prevById.containsKey(sub.subsectionId())
                    ? prevById.get(sub.subsectionId())
                    : ((previousSubs != null && i < previousSubs.size()) ? previousSubs.get(i) : null);
            List<SourceCitation> citations = !sub.citations().isEmpty()
                    ? sub.citations()
                    : (prev != null ? prev.citations() : List.of());
            List<ConfidenceBadge> badges = !sub.confidenceBadges().isEmpty()
                    ? sub.confidenceBadges()
                    : (prev != null ? prev.confidenceBadges() : List.of());
            List<String> sourceSlotIds = !sub.sourceSlotIds().isEmpty()
                    ? sub.sourceSlotIds()
                    : (prev != null ? prev.sourceSlotIds() : List.of());
            boolean hasMissing = sub.hasMissingInputs() || containsMissingInSubsection(sub);

            result.add(new PsstSubsection(
                    sub.subsectionId(),
                    sub.title(),
                    sub.paragraphs(),
                    sub.bullets(),
                    sub.tables(),
                    sourceSlotIds,
                    badges,
                    hallucinationGuardService.sanitizeAndDeduplicateCitations(citations),
                    hasMissing
            ));
        }
        return result.isEmpty() && previousSubs != null ? previousSubs : result;
    }

    private PsstSection renderSectionWithTextFormats(PsstSection section) {
        String md = markdownRendererService.renderSectionMarkdown(section);
        String plain = markdownRendererService.renderSectionPlainText(section);
        return new PsstSection(
                section.sectionCode(),
                section.sectionTitle(),
                section.summary(),
                section.subsections(),
                md,
                plain
        );
    }

    private List<SourceCitation> collectAllCitations(
            List<SlotItem> slots,
            List<PsstSection> sections,
            List<SourceCitation> extraCitations
    ) {
        List<SourceCitation> combined = new ArrayList<>();
        if (slots != null) {
            for (SlotItem slot : slots) {
                if (slot != null && slot.citations() != null) {
                    combined.addAll(slot.citations());
                }
            }
        }
        if (sections != null) {
            for (PsstSection section : sections) {
                if (section == null || section.subsections() == null) {
                    continue;
                }
                for (PsstSubsection sub : section.subsections()) {
                    if (sub != null && sub.citations() != null) {
                        combined.addAll(sub.citations());
                    }
                }
            }
        }
        if (extraCitations != null) {
            combined.addAll(extraCitations);
        }
        return hallucinationGuardService.sanitizeAndDeduplicateCitations(combined);
    }

    private List<String> extractMissingInputMarkers(List<PsstSection> sections) {
        Set<String> markers = new LinkedHashSet<>();
        if (sections == null) {
            return List.of();
        }
        for (PsstSection sec : sections) {
            if (sec == null || sec.subsections() == null) {
                continue;
            }
            for (PsstSubsection sub : sec.subsections()) {
                if (sub == null) {
                    continue;
                }
                if (sub.hasMissingInputs() || containsMissingInSubsection(sub)) {
                    markers.add("[" + sec.sectionCode().name() + " / " + sub.subsectionId() + "] "
                            + nonBlank(sub.title(), sub.subsectionId()) + " — "
                            + HallucinationGuardService.USER_INPUT_PLACEHOLDER);
                }
            }
        }
        return List.copyOf(markers);
    }

    private List<ExecutiveSummaryItem> buildExecutiveSummary(
            String projectTitle,
            String targetProgram,
            List<PsstSection> sections,
            Map<SectionCode, List<SlotItem>> slotsBySection
    ) {
        List<ExecutiveSummaryItem> summary = new ArrayList<>();
        summary.add(new ExecutiveSummaryItem("창업아이템명", projectTitle));
        summary.add(new ExecutiveSummaryItem("지원 목표 사업", targetProgram));

        for (PsstSection sec : sections) {
            if (sec == null) {
                continue;
            }
            String label = switch (sec.sectionCode()) {
                case P -> "1. 문제인식 (P)";
                case S1 -> "2. 실현가능성 (S1)";
                case S2 -> "3. 성장전략 (S2)";
                case T -> "4. 팀구성 (T)";
            };
            summary.add(new ExecutiveSummaryItem(label, nonBlank(sec.summary(), sec.sectionTitle())));
        }

        long totalSlots = slotsBySection.values().stream().mapToLong(List::size).sum();
        long filledSlots = slotsBySection.values().stream()
                .flatMap(List::stream)
                .filter(s -> s.status() == SlotStatus.FILLED)
                .count();
        summary.add(new ExecutiveSummaryItem("슬롯 충족 현황", filledSlots + " / " + totalSlots + "개 항목 작성 완료"));
        return List.copyOf(summary);
    }

    private List<String> buildTableOfContents(List<PsstSection> sections) {
        List<String> toc = new ArrayList<>();
        if (sections == null) {
            return toc;
        }
        for (PsstSection sec : sections) {
            if (sec == null) {
                continue;
            }
            toc.add(nonBlank(sec.sectionTitle(), sec.sectionCode().getDefaultTitle()));
            if (sec.subsections() != null) {
                for (PsstSubsection sub : sec.subsections()) {
                    if (sub != null) {
                        toc.add("  - " + nonBlank(sub.title(), sub.subsectionId()));
                    }
                }
            }
        }
        return List.copyOf(toc);
    }

    private SectionCode inferTargetSectionFromInstruction(String instruction) {
        if (!hasText(instruction)) {
            return SectionCode.P;
        }
        String lower = instruction.toLowerCase(Locale.ROOT);
        if (containsAny(lower, "팀", "대표", "경력", "역량", "예산", "사업비", "집행", "마일스톤", "자산화", "채용", "t-4")) {
            return SectionCode.T;
        }
        if (containsAny(lower, "성장", "수익", "bm", "가격", "구독", "단가", "매출", "kpi", "로드맵", "자금", "투자", "tips", "s2-3")) {
            return SectionCode.S2;
        }
        if (containsAny(lower, "실현", "솔루션", "기술", "파이프라인", "아키텍처", "mvp", "프로토타입", "voc", "가설", "진입장벽", "moat", "s1-2")) {
            return SectionCode.S1;
        }
        return SectionCode.P;
    }

    private boolean isSlotMissing(SlotItem slot) {
        return slot.status() != SlotStatus.FILLED
                || !hasText(slot.content())
                || slot.content().trim().equals(HallucinationGuardService.USER_INPUT_PLACEHOLDER);
    }

    private boolean containsMissingInSubsection(PsstSubsection sub) {
        String ph = HallucinationGuardService.USER_INPUT_PLACEHOLDER;
        boolean inParagraphs = sub.paragraphs().stream().anyMatch(p -> p != null && p.contains(ph));
        boolean inBullets = sub.bullets().stream().anyMatch(b -> b != null && b.contains(ph));
        boolean inTables = sub.tables().stream().anyMatch(t -> t != null && t.rows().stream()
                .flatMap(List::stream)
                .anyMatch(cell -> cell != null && cell.contains(ph)));
        return inParagraphs || inBullets || inTables;
    }

    private String deriveDefaultProjectTitle(String idea) {
        if (!hasText(idea)) {
            return "신규 창업 아이템 사업계획서";
        }
        String cleaned = idea.trim().replaceAll("\\s+", " ");
        return cleaned.length() <= 45 ? cleaned : cleaned.substring(0, 45) + "...";
    }

    private boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private String nonBlank(String s, String fallback) {
        return hasText(s) ? s.trim() : fallback;
    }
}
