package com.afkathon.psst.psstapi.service;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.dto.SlotExtractRequest;
import com.afkathon.psst.dto.SlotExtractResponse;
import com.afkathon.psst.dto.SlotResearchRequest;
import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.exception.ApiException;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.CriterionEvaluation;
import com.afkathon.psst.model.EvaluationResult;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.PsstSubsection;
import com.afkathon.psst.model.ResearchStatus;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SlotStatus;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.psstapi.dto.ApiBlock;
import com.afkathon.psst.psstapi.dto.ApiDeduction;
import com.afkathon.psst.psstapi.dto.ApiDocument;
import com.afkathon.psst.psstapi.dto.ApiDraftSource;
import com.afkathon.psst.psstapi.dto.ApiEvidence;
import com.afkathon.psst.psstapi.dto.ApiGrade;
import com.afkathon.psst.psstapi.dto.ApiGradeCriterion;
import com.afkathon.psst.psstapi.dto.ApiPart;
import com.afkathon.psst.psstapi.dto.ApiSection;
import com.afkathon.psst.psstapi.dto.ApiSlot;
import com.afkathon.psst.psstapi.dto.ApiSlotValue;
import com.afkathon.psst.psstapi.dto.PsstAnalyzeRequest;
import com.afkathon.psst.psstapi.dto.PsstConfigResponse;
import com.afkathon.psst.psstapi.dto.PsstDraftResponse;
import com.afkathon.psst.psstapi.dto.PsstGradeRequest;
import com.afkathon.psst.psstapi.dto.PsstGradeResponse;
import com.afkathon.psst.psstapi.dto.PsstResearchRequest;
import com.afkathon.psst.psstapi.dto.PsstResearchResponse;
import com.afkathon.psst.psstapi.dto.PsstReviseRequest;
import com.afkathon.psst.psstapi.dto.PsstReviseResponse;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.RubricSchema;
import com.afkathon.psst.schema.SchemaRegistry;
import com.afkathon.psst.service.EvaluationService;
import com.afkathon.psst.service.HallucinationGuardService;
import com.afkathon.psst.service.SlotWorkflowService;
import com.afkathon.psst.service.ai.AiEngineRouter;
import com.afkathon.psst.service.ai.GeminiApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Live FE API (/api/psst/*) orchestrating config, analyze, research, draft, grade, and revise.
 * AI_SERVER_URL 설정 시 레포 루트의 팀 Node AI 서버(ai/server.mjs)로 직접 중계한다.
 */
@Service
public class PsstApiService {

    private static final Logger log = LoggerFactory.getLogger(PsstApiService.class);
    private static final List<String> SECTION_ORDER = List.of("problem", "solution", "scaleUp", "team");
    private static final String MISSING_TEXT = HallucinationGuardService.USER_INPUT_PLACEHOLDER;
    private static final String VERIFIED_BADGE = "[출처 확인됨]";
    private static final String ESTIMATE_BADGE = "[추정치]";
    private static final int MAX_BLOCKS_PER_SECTION = 12;
    private static final int MAX_PARTS_PER_BLOCK = 12;
    private static final int MAX_PART_VALUE_LENGTH = 2500;
    private static final Pattern UNVERIFIED_NUMBER_PATTERN = Pattern.compile(
            "\\p{N}|(?:^|[\\s(])(?:[영공일이삼사오육칠팔구십백천만억조]+|한|두|세|네|다섯|여섯|일곱|여덟|아홉|열)\\s*(?:퍼센트|프로|만\\s*원|원|달러|개사|건|곳|명|배|년|개월|주간|일간)(?=$|[\\s.,)])"
    );

    private final SchemaRegistry schemaRegistry;
    private final SlotWorkflowService slotWorkflowService;
    private final HallucinationGuardService hallucinationGuardService;
    private final EvaluationService evaluationService;
    private final AiEngineRouter aiEngineRouter;
    private final GeminiApiClient geminiApiClient;
    private final AppProperties appProperties;
    private final EvidenceProofService evidenceProofService;
    private final AiServerProxyClient aiServerProxyClient;

    public PsstApiService(
            SchemaRegistry schemaRegistry,
            SlotWorkflowService slotWorkflowService,
            HallucinationGuardService hallucinationGuardService,
            EvaluationService evaluationService,
            AiEngineRouter aiEngineRouter,
            GeminiApiClient geminiApiClient,
            AppProperties appProperties,
            EvidenceProofService evidenceProofService,
            AiServerProxyClient aiServerProxyClient
    ) {
        this.schemaRegistry = schemaRegistry;
        this.slotWorkflowService = slotWorkflowService;
        this.hallucinationGuardService = hallucinationGuardService;
        this.evaluationService = evaluationService;
        this.aiEngineRouter = aiEngineRouter;
        this.geminiApiClient = geminiApiClient;
        this.appProperties = appProperties;
        this.evidenceProofService = evidenceProofService;
        this.aiServerProxyClient = aiServerProxyClient;
    }

    // -------------------------------------------------------------------------
    // GET /api/psst/config
    // -------------------------------------------------------------------------
    public PsstConfigResponse getConfig() {
        if (aiServerProxyClient.isEnabled()) {
            return aiServerProxyClient.get("/api/psst/config", PsstConfigResponse.class);
        }
        List<PsstConfigResponse.ConfigSlot> configSlots = schemaRegistry.getAllSlots().stream()
                .map(def -> new PsstConfigResponse.ConfigSlot(
                        def.id(),
                        toApiSectionId(def.sectionCode()),
                        def.title(),
                        def.writingPattern().isEmpty() ? def.title() : String.join("\n", def.writingPattern()),
                        def.researchable() ? new PsstConfigResponse.ResearchConfig(def.title(), List.of()) : null
                ))
                .toList();

        boolean aiConfigured = "gemini".equals(aiEngineRouter.activeMode());
        return new PsstConfigResponse(
                new PsstConfigResponse.SlotsConfig(configVersion(), configSlots),
                rubricVersion(),
                aiConfigured
        );
    }

    // -------------------------------------------------------------------------
    // POST /api/psst/analyze
    // -------------------------------------------------------------------------
    public ApiDraftSource analyze(PsstAnalyzeRequest request) {
        if (aiServerProxyClient.isEnabled()) {
            return aiServerProxyClient.post("/api/psst/analyze", request, ApiDraftSource.class);
        }
        String rawIdea = request != null ? request.idea() : null;
        SlotExtractResponse extracted = slotWorkflowService.extractSlots(new SlotExtractRequest(rawIdea, null, null));

        Map<String, SlotItem> byId = new LinkedHashMap<>();
        for (SlotItem item : extracted.slots()) {
            byId.put(item.slotId(), item);
        }

        List<ApiSlot> apiSlots = new ArrayList<>();
        for (PsstSlotSchema.SlotDefinition def : schemaRegistry.getAllSlots()) {
            SlotItem slot = byId.get(def.id());
            boolean filled = slot != null && slot.status() == SlotStatus.FILLED && hasText(slot.content());
            if (filled) {
                apiSlots.add(new ApiSlot(def.id(), new ApiSlotValue.Idea(slot.content().trim()), null));
            } else if (def.researchable()) {
                apiSlots.add(new ApiSlot(def.id(), null, null));
            } else {
                String question = (slot != null && hasText(slot.followUpQuestion()))
                        ? slot.followUpQuestion().trim()
                        : nonBlank(def.promptQuestion(), def.title() + " 내용을 입력해 주세요.");
                apiSlots.add(new ApiSlot(def.id(), null, question));
            }
        }

        return new ApiDraftSource(configVersion(), List.copyOf(apiSlots), List.of());
    }

    // -------------------------------------------------------------------------
    // POST /api/psst/research
    // -------------------------------------------------------------------------
    public PsstResearchResponse research(PsstResearchRequest request) {
        if (aiServerProxyClient.isEnabled()) {
            return aiServerProxyClient.post("/api/psst/research", request, PsstResearchResponse.class);
        }
        if (request == null || !hasText(request.slotId()) || !hasText(request.topic())) {
            throw badRequest("INVALID_RESEARCH_INPUT", "slotId와 topic을 모두 입력해 주세요.");
        }
        String slotId = request.slotId().trim();
        String topic = request.topic().trim();

        PsstSlotSchema.SlotDefinition slotDef = schemaRegistry.findSlot(slotId)
                .orElseThrow(() -> badRequest("UNKNOWN_SLOT_ID", "승인되지 않은 PSST 슬롯 ID입니다: " + slotId));

        if (!slotDef.researchable()) {
            throw badRequest("SLOT_NOT_RESEARCHABLE", "웹 조사가 지원되지 않는 슬롯입니다: " + slotId);
        }

        // NFR-002: 실시간 웹 검색 엔진(Gemini Search Grounding 또는 ai/server.mjs)이 구성되지 않은 mock 모드에서는
        // 가짜 출처를 [출처 확인됨]으로 서명하지 않고 [사용자 입력 필요]로 정직하게 반환한다.
        if (!"gemini".equals(aiEngineRouter.activeMode())) {
            return PsstResearchResponse.needsInput(slotId, MISSING_TEXT, "search_not_configured", true);
        }

        SlotResearchResponse researchResp = slotWorkflowService.researchSlot(
                new SlotResearchRequest(topic, slotId, List.of(), topic)
        );

        if (researchResp.researchStatus() != ResearchStatus.VERIFIED
                || researchResp.citations() == null
                || researchResp.citations().isEmpty()) {
            String reason = researchResp.researchStatus() == ResearchStatus.FAILED_RETRYABLE
                    ? "failed_retryable"
                    : "no_evidence";
            return PsstResearchResponse.needsInput(slotId, MISSING_TEXT, reason, true);
        }

        List<SlotResearchResponse.ResearchFinding> verifiedFindings = researchResp.findings() != null
                ? researchResp.findings().stream()
                        .filter(f -> f != null && f.badge() == ConfidenceBadge.VERIFIED_SOURCE && hasText(f.statement()))
                        .toList()
                : List.of();

        List<ApiEvidence> signedEvidence = new ArrayList<>();
        Set<String> seenQuotes = new LinkedHashSet<>();

        for (SourceCitation citation : researchResp.citations()) {
            if (citation == null || citation.badge() != ConfidenceBadge.VERIFIED_SOURCE) continue;
            String validUrl = hallucinationGuardService.sanitizeHttpUrl(citation.url());
            if (validUrl == null) continue;

            String quote = resolveVerifiedQuoteForCitation(citation, verifiedFindings);
            if (!hasText(quote) || !seenQuotes.add(quote)) {
                continue;
            }
            String title = clamp(nonBlank(citation.title(), hallucinationGuardService.extractDomain(validUrl)), 300);
            String id = UUID.randomUUID().toString();
            signedEvidence.add(evidenceProofService.sign(id, slotId, clamp(quote, 2500), validUrl, title));
            if (signedEvidence.size() == 5) {
                break;
            }
        }

        if (signedEvidence.isEmpty()) {
            return PsstResearchResponse.needsInput(slotId, MISSING_TEXT, "no_evidence", true);
        }
        return PsstResearchResponse.found(slotId, List.copyOf(signedEvidence));
    }

    // -------------------------------------------------------------------------
    // POST /api/psst/draft
    // -------------------------------------------------------------------------
    public PsstDraftResponse draft(ApiDraftSource request) {
        if (aiServerProxyClient.isEnabled()) {
            return aiServerProxyClient.post("/api/psst/draft", request, PsstDraftResponse.class);
        }
        if (request == null) {
            throw badRequest("INVALID_INPUT", "초안 생성 요청 본문이 비어 있습니다.");
        }
        ValidatedState state = validateStageState(request.slotsVersion(), request.slots(), request.evidence());

        List<ApiSection> sections = null;
        if ("gemini".equals(aiEngineRouter.activeMode())) {
            sections = tryDraftWithGemini(request, state);
        }
        if (sections == null) {
            sections = synthesizeDraftSections(request.slots(), request.evidence(), state);
        }
        validateSections(sections, state);

        ApiDocument document = new ApiDocument(
                configVersion(),
                request.slots(),
                request.evidence(),
                UUID.randomUUID().toString(),
                sections
        );
        return new PsstDraftResponse(document);
    }

    // -------------------------------------------------------------------------
    // POST /api/psst/grade
    // -------------------------------------------------------------------------
    public PsstGradeResponse grade(PsstGradeRequest request) {
        if (aiServerProxyClient.isEnabled()) {
            return aiServerProxyClient.post("/api/psst/grade", request, PsstGradeResponse.class);
        }
        if (request == null || request.document() == null) {
            throw badRequest("INVALID_INPUT", "채점할 문서(document)가 누락되었습니다.");
        }
        ApiDocument doc = request.document();
        validateUuid(doc.revision(), "revision");
        ValidatedState state = validateStageState(doc.slotsVersion(), doc.slots(), doc.evidence());
        Map<String, ApiSection> sectionMap = validateSections(doc.sections(), state);

        Map<String, String> renderedTexts = renderSectionTexts(doc, sectionMap, state);
        PsstDocument internalDoc = toInternalDocument(doc, sectionMap, renderedTexts, state);

        EvaluationResult evalResult = evaluationService.evaluateInternal(internalDoc, null);
        RubricSchema rubric = schemaRegistry.getRubricSchema();

        Set<String> missingSlotIds = new LinkedHashSet<>();
        for (ApiSlot slot : doc.slots()) {
            if (slot.value() == null) {
                missingSlotIds.add(slot.id());
            }
        }

        List<ApiGradeCriterion> criteria = new ArrayList<>();
        int total = 0;
        int maxTotal = 0;

        for (CriterionEvaluation item : evalResult.items()) {
            RubricSchema.CriterionView rubricDef = schemaRegistry.findCriterion(item.criterionId()).orElse(null);
            int maxPoints = item.maxScore();
            int points = Math.max(0, Math.min(maxPoints, item.score()));
            List<String> candidateSectionIds = resolveCandidateSectionIds(item, rubricDef);

            ApiDeduction deduction = null;
            if (points < maxPoints) {
                deduction = buildDeduction(item, rubricDef, candidateSectionIds, missingSlotIds, renderedTexts, state);
            }

            total += points;
            maxTotal += maxPoints;
            criteria.add(new ApiGradeCriterion(item.criterionId(), item.criterionName(), points, maxPoints, deduction));
        }

        String model = "gemini".equals(aiEngineRouter.activeMode())
                ? appProperties.getAi().getGemini().getEvaluationModel()
                : "deterministic-rubric";
        String scorer = aiEngineRouter.activeMode() + ":" + model;

        ApiGrade grade = new ApiGrade(
                doc.revision(),
                rubricVersion(),
                scorer,
                total,
                maxTotal > 0 ? maxTotal : rubric.maxTotalScore(),
                List.copyOf(criteria)
        );
        return new PsstGradeResponse(grade);
    }

    // -------------------------------------------------------------------------
    // POST /api/psst/revise
    // -------------------------------------------------------------------------
    public PsstReviseResponse revise(PsstReviseRequest request) {
        if (aiServerProxyClient.isEnabled()) {
            return aiServerProxyClient.post("/api/psst/revise", request, PsstReviseResponse.class);
        }
        if (request == null || request.document() == null) {
            throw badRequest("INVALID_INPUT", "수정할 문서(document)가 누락되었습니다.");
        }
        if (!hasText(request.sectionId()) || !SECTION_ORDER.contains(request.sectionId().trim())) {
            throw badRequest("INVALID_SECTION_ID", "sectionId는 problem, solution, scaleUp, team 중 하나여야 합니다.");
        }
        if (!hasText(request.instruction())) {
            throw badRequest("EMPTY_INSTRUCTION", "섹션 수정 지시(instruction)를 입력해 주세요.");
        }

        String sectionId = request.sectionId().trim();
        String instruction = request.instruction().trim();
        ApiDocument doc = request.document();
        validateUuid(doc.revision(), "revision");
        ValidatedState state = validateStageState(doc.slotsVersion(), doc.slots(), doc.evidence());
        Map<String, ApiSection> sectionMap = validateSections(doc.sections(), state);

        ApiSection existingSection = sectionMap.get(sectionId);
        ApiSection revisedSection = null;
        if ("gemini".equals(aiEngineRouter.activeMode())) {
            revisedSection = tryReviseWithGemini(doc, existingSection, instruction, state);
        }
        if (revisedSection == null) {
            revisedSection = synthesizeRevisedSection(existingSection, instruction, doc, state);
        }
        validateSingleSection(revisedSection, state);

        String newRevision = UUID.randomUUID().toString();
        return new PsstReviseResponse(doc.revision(), newRevision, revisedSection);
    }

    // =========================================================================
    // Validation & State Helpers
    // =========================================================================

    private ValidatedState validateStageState(String slotsVersion, List<ApiSlot> slots, List<ApiEvidence> evidenceList) {
        String expectedVersion = configVersion();
        if (!expectedVersion.equals(slotsVersion)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "slots_changed",
                    "슬롯 정의가 변경되었습니다. 아이디어를 다시 분석해 주세요.",
                    false,
                    List.of("GET /api/psst/config로 최신 슬롯 정의를 확인해 주세요.")
            );
        }

        List<PsstSlotSchema.SlotDefinition> definitions = schemaRegistry.getAllSlots();
        if (slots == null || slots.size() != definitions.size()) {
            throw badRequest("INVALID_INPUT", "승인된 PSST 슬롯 " + definitions.size() + "개가 모두 포함되어야 합니다.");
        }

        Map<String, ApiSlot> slotById = new LinkedHashMap<>();
        for (ApiSlot slot : slots) {
            if (slot == null || !hasText(slot.id())) {
                throw badRequest("INVALID_INPUT", "슬롯 ID가 비어 있습니다.");
            }
            if (slotById.put(slot.id(), slot) != null) {
                throw badRequest("INVALID_INPUT", "중복된 슬롯 ID가 포함되어 있습니다: " + slot.id());
            }
        }
        for (PsstSlotSchema.SlotDefinition def : definitions) {
            if (!slotById.containsKey(def.id())) {
                throw badRequest("INVALID_INPUT", "필수 PSST 슬롯이 누락되었습니다: " + def.id());
            }
        }

        Map<String, ApiEvidence> evidenceById = new LinkedHashMap<>();
        if (evidenceList != null) {
            for (ApiEvidence ev : evidenceList) {
                if (ev == null || !isValidUuid(ev.id()) || !slotById.containsKey(ev.slotId())) {
                    throw badRequest("INVALID_EVIDENCE", "근거 자료의 ID 또는 슬롯 ID가 올바르지 않습니다.");
                }
                if (hallucinationGuardService.sanitizeHttpUrl(ev.url()) == null) {
                    throw badRequest("INVALID_EVIDENCE", "근거 자료 URL이 유효한 http/https 형식이 아닙니다.");
                }
                if (!evidenceProofService.verifies(ev)) {
                    throw badRequest("INVALID_EVIDENCE_PROOF", "근거 자료의 무결성 서명(proof)이 유효하지 않습니다.");
                }
                if (evidenceById.put(ev.id(), ev) != null) {
                    throw badRequest("INVALID_EVIDENCE", "중복된 근거 ID가 포함되어 있습니다: " + ev.id());
                }
            }
        }

        for (ApiSlot slot : slots) {
            ApiSlotValue val = slot.value();
            if (val instanceof ApiSlotValue.Research r) {
                if (r.evidenceIds().isEmpty()) {
                    throw badRequest("INVALID_INPUT", "research 슬롯 값에는 최소 1개의 evidenceId가 필요합니다: " + slot.id());
                }
                for (String evId : r.evidenceIds()) {
                    ApiEvidence ev = evidenceById.get(evId);
                    if (ev == null || !slot.id().equals(ev.slotId())) {
                        throw badRequest("INVALID_INPUT", "슬롯 " + slot.id() + "의 evidenceId 참조가 유효하지 않습니다: " + evId);
                    }
                }
            } else if (val instanceof ApiSlotValue.Estimate est) {
                if (!hasText(est.text()) || !hasText(est.assumptions())) {
                    throw badRequest("INVALID_INPUT", "estimate 슬롯 값에는 text와 assumptions가 필요합니다: " + slot.id());
                }
                for (String evId : est.evidenceIds()) {
                    if (!evidenceById.containsKey(evId)) {
                        throw badRequest("INVALID_INPUT", "슬롯 " + slot.id() + "의 evidenceId 참조가 유효하지 않습니다: " + evId);
                    }
                }
            } else if (val instanceof ApiSlotValue.Idea idea && !hasText(idea.text())) {
                throw badRequest("INVALID_INPUT", "idea 슬롯 값의 text가 비어 있습니다: " + slot.id());
            } else if (val instanceof ApiSlotValue.Answer ans && !hasText(ans.text())) {
                throw badRequest("INVALID_INPUT", "answer 슬롯 값의 text가 비어 있습니다: " + slot.id());
            }
        }

        return new ValidatedState(definitions, slotById, evidenceById);
    }

    private Map<String, ApiSection> validateSections(List<ApiSection> sections, ValidatedState state) {
        if (sections == null || sections.size() != SECTION_ORDER.size()) {
            throw badRequest("INVALID_DOCUMENT", "PSST 문서는 4개 섹션(problem, solution, scaleUp, team)을 모두 포함해야 합니다.");
        }
        Map<String, ApiSection> byId = new LinkedHashMap<>();
        for (ApiSection section : sections) {
            if (section == null || !SECTION_ORDER.contains(section.id())) {
                throw badRequest("INVALID_DOCUMENT", "유효하지 않은 섹션 ID입니다.");
            }
            if (byId.put(section.id(), section) != null) {
                throw badRequest("INVALID_DOCUMENT", "중복된 섹션 ID가 포함되어 있습니다: " + section.id());
            }
            validateSingleSection(section, state);
        }
        for (String expectedId : SECTION_ORDER) {
            if (!byId.containsKey(expectedId)) {
                throw badRequest("INVALID_DOCUMENT", "필수 섹션이 누락되었습니다: " + expectedId);
            }
        }
        return byId;
    }

    private void validateSingleSection(ApiSection section, ValidatedState state) {
        if (section.blocks() == null || section.blocks().isEmpty()) {
            throw badRequest("INVALID_DOCUMENT", "섹션(" + section.id() + ")에는 최소 1개의 블록이 필요합니다.");
        }
        if (section.blocks().size() > MAX_BLOCKS_PER_SECTION) {
            throw badRequest("INVALID_DOCUMENT", "섹션당 블록은 최대 " + MAX_BLOCKS_PER_SECTION + "개까지 허용됩니다.");
        }
        for (ApiBlock block : section.blocks()) {
            if (block == null || (!"paragraph".equals(block.style()) && !"bullet".equals(block.style()))) {
                throw badRequest("INVALID_DOCUMENT", "블록 style은 paragraph 또는 bullet이어야 합니다.");
            }
            if (block.parts() == null || block.parts().isEmpty()) {
                throw badRequest("INVALID_DOCUMENT", "블록 parts가 비어 있습니다.");
            }
            if (block.parts().size() > MAX_PARTS_PER_BLOCK) {
                throw badRequest("INVALID_DOCUMENT", "블록당 part는 최대 " + MAX_PARTS_PER_BLOCK + "개까지 허용됩니다.");
            }
            List<String> proseSpan = new ArrayList<>();
            for (ApiPart part : block.parts()) {
                if (part == null || !hasText(part.kind()) || !hasText(part.value())) {
                    throw badRequest("INVALID_DOCUMENT", "블록 part의 kind 또는 value가 비어 있습니다.");
                }
                if (part.value().length() > MAX_PART_VALUE_LENGTH) {
                    throw badRequest("INVALID_DOCUMENT", "블록 part 길이는 최대 " + MAX_PART_VALUE_LENGTH + "자까지 허용됩니다.");
                }
                switch (part.kind()) {
                    case "text" -> proseSpan.add(part.value());
                    case "slot" -> {
                        rejectUnverifiedNumbers(proseSpan);
                        proseSpan.clear();
                        if (!state.slotById().containsKey(part.value())) {
                            throw badRequest("INVALID_DOCUMENT", "알 수 없는 슬롯 참조입니다: " + part.value());
                        }
                    }
                    case "evidence" -> {
                        rejectUnverifiedNumbers(proseSpan);
                        proseSpan.clear();
                        if (!state.evidenceById().containsKey(part.value())) {
                            throw badRequest("INVALID_DOCUMENT", "알 수 없는 근거 참조입니다: " + part.value());
                        }
                    }
                    default -> throw badRequest("INVALID_DOCUMENT", "지원하지 않는 part kind입니다: " + part.kind());
                }
            }
            rejectUnverifiedNumbers(proseSpan);
        }
    }

    private void rejectUnverifiedNumbers(List<String> proseParts) {
        if (proseParts.isEmpty()) {
            return;
        }
        String joined = String.join(" ", proseParts);
        if (UNVERIFIED_NUMBER_PATTERN.matcher(joined).find()) {
            throw badRequest(
                    "UNVERIFIED_NUMBER_IN_TEXT",
                    "텍스트 블록(kind=text)에는 미검증 숫자를 직접 작성할 수 없습니다. 수치는 slot 또는 서명된 evidence 참조로만 포함해 주세요."
            );
        }
    }

    // =========================================================================
    // Document Rendering (matching ai/document.mjs) & Internal Mapping
    // =========================================================================

    private Map<String, String> renderSectionTexts(
            ApiDocument doc,
            Map<String, ApiSection> sectionMap,
            ValidatedState state
    ) {
        Map<String, List<RenderedPart>> summaryBySlotId = new LinkedHashMap<>();
        Map<String, List<String>> slotIdsBySectionId = new LinkedHashMap<>();
        for (String secId : SECTION_ORDER) {
            slotIdsBySectionId.put(secId, new ArrayList<>());
        }

        for (PsstSlotSchema.SlotDefinition def : state.definitions()) {
            String secId = toApiSectionId(def.sectionCode());
            slotIdsBySectionId.get(secId).add(def.id());

            ApiSlot slot = state.slotById().get(def.id());
            ApiSlotValue val = slot.value();
            List<RenderedPart> parts = new ArrayList<>();
            if (val == null) {
                parts.add(new RenderedPart(MISSING_TEXT, MISSING_TEXT));
            } else if (val instanceof ApiSlotValue.Research r) {
                for (String evId : r.evidenceIds()) {
                    ApiEvidence ev = state.evidenceById().get(evId);
                    parts.add(new RenderedPart(ev.quote(), VERIFIED_BADGE));
                }
            } else if (val instanceof ApiSlotValue.Estimate est) {
                parts.add(new RenderedPart(est.text() + " (가정: " + est.assumptions() + ")", ESTIMATE_BADGE));
            } else if (val instanceof ApiSlotValue.Idea idea) {
                parts.add(new RenderedPart(idea.text(), null));
            } else if (val instanceof ApiSlotValue.Answer ans) {
                parts.add(new RenderedPart(ans.text(), null));
            }
            summaryBySlotId.put(def.id(), parts);
        }

        Map<String, String> texts = new LinkedHashMap<>();
        for (String secId : SECTION_ORDER) {
            ApiSection section = sectionMap.get(secId);
            List<String> lines = new ArrayList<>();
            for (ApiBlock block : section.blocks()) {
                StringBuilder line = new StringBuilder("bullet".equals(block.style()) ? "- " : "");
                List<String> renderedParts = new ArrayList<>();
                for (ApiPart part : block.parts()) {
                    switch (part.kind()) {
                        case "slot" -> {
                            for (RenderedPart rp : summaryBySlotId.get(part.value())) {
                                renderedParts.add(formatRenderedPart(rp));
                            }
                        }
                        case "evidence" -> {
                            ApiEvidence ev = state.evidenceById().get(part.value());
                            renderedParts.add(formatRenderedPart(new RenderedPart(ev.quote(), VERIFIED_BADGE)));
                        }
                        default -> renderedParts.add(part.value());
                    }
                }
                line.append(String.join(" ", renderedParts));
                lines.add(line.toString());
            }

            for (String slotId : slotIdsBySectionId.get(secId)) {
                PsstSlotSchema.SlotDefinition def = schemaRegistry.findSlot(slotId).orElseThrow();
                List<String> rowParts = summaryBySlotId.get(slotId).stream()
                        .map(this::formatRenderedPart)
                        .toList();
                lines.add(def.title() + ": " + String.join(" / ", rowParts));
            }

            texts.put(secId, String.join("\n", lines));
        }
        return texts;
    }

    private String formatRenderedPart(RenderedPart part) {
        if (part.badge() != null && !part.badge().equals(part.text())) {
            return part.text() + " " + part.badge();
        }
        return part.text();
    }

    private PsstDocument toInternalDocument(
            ApiDocument doc,
            Map<String, ApiSection> sectionMap,
            Map<String, String> renderedTexts,
            ValidatedState state
    ) {
        List<PsstSection> sections = new ArrayList<>();
        List<SourceCitation> allCitations = new ArrayList<>();
        List<String> missingMarkers = new ArrayList<>();

        for (String secId : SECTION_ORDER) {
            SectionCode code = toSectionCode(secId);
            String renderedText = renderedTexts.getOrDefault(secId, "");
            List<PsstSlotSchema.SlotDefinition> slotDefs = schemaRegistry.getSlotsBySection(code);

            List<SourceCitation> secCitations = new ArrayList<>();
            for (ApiEvidence ev : doc.evidence()) {
                PsstSlotSchema.SlotDefinition evSlot = schemaRegistry.findSlot(ev.slotId()).orElse(null);
                if (evSlot != null && evSlot.sectionCode() == code) {
                    SourceCitation sc = SourceCitation.of(
                            ev.id(),
                            ev.title(),
                            ev.url(),
                            hallucinationGuardService.extractDomain(ev.url()),
                            ev.quote(),
                            ConfidenceBadge.VERIFIED_SOURCE
                    );
                    secCitations.add(sc);
                    allCitations.add(sc);
                }
            }

            List<String> blockLines = List.of(renderedText.split("\\R"));
            List<PsstSubsection> subsections = new ArrayList<>();
            for (int i = 0; i < slotDefs.size(); i++) {
                PsstSlotSchema.SlotDefinition def = slotDefs.get(i);
                ApiSlot apiSlot = state.slotById().get(def.id());
                boolean slotEmpty = apiSlot.value() == null;
                boolean hasMissing = slotEmpty;
                if (slotEmpty) {
                    missingMarkers.add("[" + code.name() + " / " + def.id() + "] " + def.title());
                }

                List<ConfidenceBadge> badges = new ArrayList<>();
                if (hasMissing) {
                    badges.add(ConfidenceBadge.USER_INPUT_REQUIRED);
                } else if (apiSlot.value() instanceof ApiSlotValue.Research) {
                    badges.add(ConfidenceBadge.VERIFIED_SOURCE);
                } else if (apiSlot.value() instanceof ApiSlotValue.Estimate) {
                    badges.add(ConfidenceBadge.ESTIMATED);
                } else {
                    badges.add(ConfidenceBadge.USER_PROVIDED);
                }

                List<String> paragraphs = i == 0 ? List.of(renderedText) : List.of();
                List<String> bullets = i == 0 ? blockLines : List.of();
                subsections.add(new PsstSubsection(
                        def.id(),
                        def.id() + ". " + def.title(),
                        paragraphs,
                        bullets,
                        List.of(),
                        List.of(def.id()),
                        badges,
                        secCitations,
                        hasMissing
                ));
            }

            sections.add(new PsstSection(
                    code,
                    code.getDefaultTitle(),
                    renderedText,
                    subsections,
                    "",
                    renderedText
            ));
        }

        return new PsstDocument(
                doc.revision(),
                "PSST 사업계획서",
                "정부지원사업 공통 PSST",
                1,
                Instant.now().toString(),
                List.of(),
                List.of(),
                sections,
                hallucinationGuardService.sanitizeAndDeduplicateCitations(allCitations),
                missingMarkers,
                ""
        );
    }

    // =========================================================================
    // Draft / Revise Synthesis & Gemini Support
    // =========================================================================

    private List<ApiSection> synthesizeDraftSections(
            List<ApiSlot> slots,
            List<ApiEvidence> evidence,
            ValidatedState state
    ) {
        Map<String, List<ApiEvidence>> evidenceBySlot = new LinkedHashMap<>();
        for (ApiEvidence ev : evidence) {
            evidenceBySlot.computeIfAbsent(ev.slotId(), k -> new ArrayList<>()).add(ev);
        }

        List<ApiSection> sections = new ArrayList<>();
        for (String secId : SECTION_ORDER) {
            SectionCode code = toSectionCode(secId);
            List<PsstSlotSchema.SlotDefinition> defs = schemaRegistry.getSlotsBySection(code);

            List<ApiBlock> blocks = new ArrayList<>();
            blocks.add(new ApiBlock("paragraph", List.of(
                    new ApiPart("text", switch (secId) {
                        case "problem" -> "해결하려는 현장 문제와 목표 시장 및 기존 대안의 한계를 정리합니다.";
                        case "solution" -> "핵심 제품 구성과 기술 구현 구조 및 현장 검증 계획을 제시합니다.";
                        case "scaleUp" -> "수익 구조와 시장 확대 로드맵 및 성장 자금 조달 방향을 제시합니다.";
                        default -> "단기 실행 마일스톤과 데이터 확장 및 핵심 팀 역량을 정리합니다.";
                    })
            )));

            for (PsstSlotSchema.SlotDefinition def : defs) {
                ApiSlot slot = state.slotById().get(def.id());
                List<ApiPart> parts = new ArrayList<>();
                String safeLabel = stripNumbersFromLabel(def.title());
                parts.add(new ApiPart("text", safeLabel + ": "));
                parts.add(new ApiPart("slot", def.id()));

                if (!(slot.value() instanceof ApiSlotValue.Research)) {
                    List<ApiEvidence> slotEv = evidenceBySlot.getOrDefault(def.id(), List.of());
                    if (!slotEv.isEmpty()) {
                        parts.add(new ApiPart("text", " / 참고 근거: "));
                        parts.add(new ApiPart("evidence", slotEv.getFirst().id()));
                    }
                }
                blocks.add(new ApiBlock("bullet", parts));
            }

            sections.add(new ApiSection(secId, blocks));
        }
        return sections;
    }

    private List<ApiSection> tryDraftWithGemini(ApiDraftSource source, ValidatedState state) {
        try {
            String model = appProperties.getAi().getGemini().getModel();
            String systemPrompt = """
                    당신은 한국 정부지원사업 PSST 사업계획서 작성 코파일럿입니다.
                    제공된 슬롯(slots)과 근거(evidence)만 사용해 problem, solution, scaleUp, team 4개 섹션을 작성하세요.
                    규칙:
                    1. 반드시 {"sections":[{"id":"problem|solution|scaleUp|team","blocks":[{"style":"paragraph|bullet","parts":[{"kind":"text|slot|evidence","value":"..."}]}]}]} JSON만 반환하세요.
                    2. 4개 섹션(problem, solution, scaleUp, team)을 순서대로 모두 포함하세요.
                    3. kind="slot"일 때 value는 반드시 제공된 유효한 슬롯 ID여야 합니다.
                    4. kind="evidence"일 때 value는 반드시 제공된 유효한 근거 UUID여야 합니다.
                    5. 없는 수치·사실을 지어내지 말고, 수치가 필요한 부분은 slot 또는 evidence 참조로 연결하세요.
                    """;
            String userPrompt = "슬롯 정의: " + state.definitions().stream()
                    .map(d -> d.id() + "(" + toApiSectionId(d.sectionCode()) + "): " + d.title())
                    .toList()
                    + "\n슬롯 값: " + source.slots()
                    + "\n근거 목록: " + source.evidence().stream()
                    .map(e -> e.id() + "(" + e.slotId() + "): " + e.quote())
                    .toList();

            JsonNode root = geminiApiClient.generateJson(
                    model, systemPrompt, userPrompt, appProperties.getAi().getGemini().getGenerationTemperature()
            );
            List<ApiSection> parsed = parseSectionsFromGemini(root.path("sections"));
            validateSections(parsed, state);
            return parsed;
        } catch (Exception ex) {
            log.warn("Gemini /api/psst/draft failed, falling back to deterministic synthesis: {}", ex.getMessage());
            return null;
        }
    }

    private ApiSection synthesizeRevisedSection(
            ApiSection existingSection,
            String instruction,
            ApiDocument doc,
            ValidatedState state
    ) {
        List<ApiBlock> blocks = new ArrayList<>();
        for (ApiBlock block : existingSection.blocks()) {
            blocks.add(block);
        }

        // NFR-002: 사용자 지시 원문에 포함된 미검증 숫자·사실을 계획서 본문에 그대로 넣지 않고,
        // 숫자 없는 구조화 논리 보강 문장만 추가한다. (최대 블록 수 12개 준수)
        String qualitativeRefinement = switch (existingSection.id()) {
            case "problem" -> "타깃 고객 페인포인트와 기존 대안의 구조적 한계를 기대-현실 격차로 연결하고, 시장 산출 근거 및 검증 지표를 명확히 구조화합니다.";
            case "solution" -> "핵심 기술 파이프라인과 경쟁 대비 차별적 진입장벽을 중심으로 현장 수요 검증 및 KPI 관리 체계를 구체화합니다.";
            case "scaleUp" -> "반복 매출 중심의 단위 경제성 구조와 단계별 시장 확산 로드맵, 자금 조달 및 KPI 관리 체계를 정합적으로 연계합니다.";
            default -> "대표자와 핵심 팀원의 역할 분담, 축적 데이터 자산화 및 단기 마일스톤 실행 검증 체계를 명확히 제시합니다.";
        };

        boolean alreadyHasRefinement = blocks.stream()
                .flatMap(b -> b.parts().stream())
                .anyMatch(p -> "text".equals(p.kind()) && qualitativeRefinement.equals(p.value()));

        if (!alreadyHasRefinement && blocks.size() < MAX_BLOCKS_PER_SECTION) {
            blocks.add(new ApiBlock("bullet", List.of(new ApiPart("text", qualitativeRefinement))));
        }

        return new ApiSection(existingSection.id(), blocks);
    }

    private ApiSection tryReviseWithGemini(
            ApiDocument doc,
            ApiSection existingSection,
            String instruction,
            ValidatedState state
    ) {
        try {
            String model = appProperties.getAi().getGemini().getModel();
            String systemPrompt = """
                    당신은 한국 정부지원사업 PSST 사업계획서 전문 컨설턴트입니다.
                    요청된 단일 섹션만 수정 지시(instruction)에 맞춰 보완하세요.
                    규칙:
                    1. 반드시 {"section":{"id":"...","blocks":[{"style":"paragraph|bullet","parts":[{"kind":"text|slot|evidence","value":"..."}]}]}} JSON만 반환하세요.
                    2. section.id는 요청된 sectionId와 정확히 같아야 하며, 블록은 최대 12개, 블록당 part는 최대 12개입니다.
                    3. 지시에 포함된 미검증 사실·숫자는 새로운 계획서 사실로 추가하지 마세요. kind="text" 부분에는 어떠한 숫자(아라비아 숫자·한글 수량 표현)도 포함하지 마세요.
                    4. 수치가 필요한 부분은 제공된 유효한 slot 또는 evidence 참조로만 연결하고, 기존 참조를 최대한 유지하세요.
                    """;
            String userPrompt = "대상 섹션 ID: " + existingSection.id()
                    + "\n현재 섹션 블록: " + existingSection.blocks()
                    + "\n수정 지시: " + instruction
                    + "\n사용 가능 슬롯: " + doc.slots()
                    + "\n사용 가능 근거: " + doc.evidence().stream()
                    .map(e -> e.id() + "(" + e.slotId() + "): " + e.quote())
                    .toList();

            JsonNode root = geminiApiClient.generateJson(
                    model, systemPrompt, userPrompt, appProperties.getAi().getGemini().getGenerationTemperature()
            );
            ApiSection parsed = parseSingleSectionFromGemini(root.path("section"));
            if (!existingSection.id().equals(parsed.id())) {
                return null;
            }
            validateSingleSection(parsed, state);
            return parsed;
        } catch (Exception ex) {
            log.warn("Gemini /api/psst/revise failed for section {}, falling back to deterministic update: {}",
                    existingSection.id(), ex.getMessage());
            return null;
        }
    }

    private List<ApiSection> parseSectionsFromGemini(JsonNode sectionsNode) {
        if (!sectionsNode.isArray()) {
            throw new IllegalArgumentException("sections array missing");
        }
        Map<String, ApiSection> parsedById = new LinkedHashMap<>();
        for (JsonNode node : sectionsNode) {
            ApiSection sec = parseSingleSectionFromGemini(node);
            parsedById.put(sec.id(), sec);
        }
        List<ApiSection> ordered = new ArrayList<>();
        for (String secId : SECTION_ORDER) {
            if (parsedById.containsKey(secId)) {
                ordered.add(parsedById.get(secId));
            }
        }
        return ordered;
    }

    private ApiSection parseSingleSectionFromGemini(JsonNode node) {
        String id = node.path("id").asText("").trim();
        List<ApiBlock> blocks = new ArrayList<>();
        JsonNode blocksNode = node.path("blocks");
        if (blocksNode.isArray()) {
            for (JsonNode b : blocksNode) {
                String style = b.path("style").asText("bullet").trim();
                List<ApiPart> parts = new ArrayList<>();
                JsonNode partsNode = b.path("parts");
                if (partsNode.isArray()) {
                    for (JsonNode p : partsNode) {
                        String kind = p.path("kind").asText("text").trim();
                        String value = p.path("value").asText("").trim();
                        if (hasText(value)) {
                            parts.add(new ApiPart(kind, clamp(value, 2500)));
                        }
                    }
                }
                if (!parts.isEmpty()) {
                    blocks.add(new ApiBlock(style, parts));
                }
            }
        }
        return new ApiSection(id, blocks);
    }

    // =========================================================================
    // Grading Deduction Helpers
    // =========================================================================

    private List<String> resolveCandidateSectionIds(CriterionEvaluation item, RubricSchema.CriterionView rubricDef) {
        List<String> ids = new ArrayList<>();
        if (item.sectionCode() != null) {
            ids.add(toApiSectionId(item.sectionCode()));
        }
        if (rubricDef != null) {
            for (SectionCode code : rubricDef.mappedSections()) {
                String apiId = toApiSectionId(code);
                if (!ids.contains(apiId)) {
                    ids.add(apiId);
                }
            }
        }
        return ids.isEmpty() ? List.of("problem") : ids;
    }

    private ApiDeduction buildDeduction(
            CriterionEvaluation item,
            RubricSchema.CriterionView rubricDef,
            List<String> candidateSectionIds,
            Set<String> missingSlotIds,
            Map<String, String> renderedTexts,
            ValidatedState state
    ) {
        String sectionId = candidateSectionIds.getFirst();

        // Check if any mapped slot (or section slot) is currently null in document.slots
        String missingSlotId = null;
        if (rubricDef != null) {
            for (String mappedSlot : rubricDef.mappedSlots()) {
                if (missingSlotIds.contains(mappedSlot)) {
                    PsstSlotSchema.SlotDefinition def = schemaRegistry.findSlot(mappedSlot).orElse(null);
                    if (def != null) {
                        String slotSectionId = toApiSectionId(def.sectionCode());
                        if (candidateSectionIds.contains(slotSectionId)) {
                            sectionId = slotSectionId;
                            missingSlotId = mappedSlot;
                            break;
                        }
                    }
                }
            }
        }

        String quote = null;
        if (missingSlotId == null) {
            String renderedSectionText = renderedTexts.getOrDefault(sectionId, "");
            quote = extractExactSubstring(renderedSectionText, item);
        }

        String reason = (item.deductions() != null && !item.deductions().isEmpty()
                && hasText(item.deductions().getFirst().reason()))
                ? item.deductions().getFirst().reason().trim()
                : item.criterionName() + " 항목의 정량 KPI와 객관적 산출 근거 보강이 필요합니다.";

        String suggestion = (item.suggestions() != null && !item.suggestions().isEmpty()
                && hasText(item.suggestions().getFirst().actionPrompt()))
                ? item.suggestions().getFirst().actionPrompt().trim()
                : (item.suggestions() != null && !item.suggestions().isEmpty()
                        && hasText(item.suggestions().getFirst().description()))
                        ? item.suggestions().getFirst().description().trim()
                        : item.criterionName() + " 기준에 맞춰 정량 지표와 실행 계획을 보강해 주세요.";

        return new ApiDeduction(
                sectionId,
                quote,
                missingSlotId,
                clamp(reason, 600),
                clamp(suggestion, 600)
        );
    }

    private String extractExactSubstring(String renderedSectionText, CriterionEvaluation item) {
        if (!hasText(renderedSectionText)) {
            return null;
        }
        if (item.deductions() != null && !item.deductions().isEmpty()) {
            String rawQuote = item.deductions().getFirst().quote();
            if (hasText(rawQuote)) {
                String clean = rawQuote.replace("...", "").trim();
                if (hasText(clean) && renderedSectionText.contains(clean)) {
                    return clamp(clean, 200);
                }
            }
        }
        for (String line : renderedSectionText.split("\\R")) {
            String trimmed = line.trim();
            if (hasText(trimmed)) {
                return clamp(trimmed, 110);
            }
        }
        return clamp(renderedSectionText.trim(), 110);
    }

    // =========================================================================
    // Utility Helpers
    // =========================================================================

    private String resolveVerifiedQuoteForCitation(
            SourceCitation citation,
            List<SlotResearchResponse.ResearchFinding> verifiedFindings
    ) {
        for (SlotResearchResponse.ResearchFinding finding : verifiedFindings) {
            if (finding != null && citation.url().equals(finding.sourceUrl()) && hasText(finding.statement())) {
                return stripLeadingBadge(finding.statement().trim());
            }
        }
        return null;
    }

    private String stripNumbersFromLabel(String label) {
        if (!hasText(label)) {
            return "핵심 항목";
        }
        String cleaned = label.replaceAll("\\p{N}+개년\\s*", "다개년 ")
                .replaceAll("\\p{N}+", "")
                .replaceAll("\\s+", " ")
                .trim();
        return cleaned.isBlank() ? "핵심 항목" : cleaned;
    }

    private String stripLeadingBadge(String text) {
        String cleaned = text;
        for (String badge : List.of(VERIFIED_BADGE, ESTIMATE_BADGE, MISSING_TEXT)) {
            if (cleaned.startsWith(badge)) {
                cleaned = cleaned.substring(badge.length()).trim();
            }
        }
        return hasText(cleaned) ? cleaned : text;
    }

    private String configVersion() {
        return "v" + schemaRegistry.getSlotSchema().schemaVersion().replace(".", "-");
    }

    private String rubricVersion() {
        return "v" + schemaRegistry.getRubricSchema().schemaVersion().replace(".", "-");
    }

    private String toApiSectionId(SectionCode code) {
        return switch (code) {
            case P -> "problem";
            case S1 -> "solution";
            case S2 -> "scaleUp";
            case T -> "team";
        };
    }

    private SectionCode toSectionCode(String sectionId) {
        return switch (sectionId) {
            case "problem" -> SectionCode.P;
            case "solution" -> SectionCode.S1;
            case "scaleUp" -> SectionCode.S2;
            case "team" -> SectionCode.T;
            default -> throw badRequest("INVALID_SECTION_ID", "유효하지 않은 섹션 ID입니다: " + sectionId);
        };
    }

    private void validateUuid(String value, String fieldName) {
        if (!isValidUuid(value)) {
            throw badRequest("INVALID_INPUT", fieldName + "은(는) 유효한 UUID 형식이어야 합니다.");
        }
    }

    private boolean isValidUuid(String value) {
        if (!hasText(value)) {
            return false;
        }
        try {
            UUID.fromString(value.trim());
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message, false, List.of());
    }

    private String clamp(String text, int maxLen) {
        if (text == null) return "";
        String t = text.trim();
        return t.length() <= maxLen ? t : t.substring(0, maxLen).trim();
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private String nonBlank(String s, String fallback) {
        return hasText(s) ? s.trim() : fallback;
    }

    private record RenderedPart(String text, String badge) {}

    private record ValidatedState(
            List<PsstSlotSchema.SlotDefinition> definitions,
            Map<String, ApiSlot> slotById,
            Map<String, ApiEvidence> evidenceById
    ) {}
}
