package com.afkathon.psst.service.ai;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.model.ChatMessage;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.CriterionEvaluation;
import com.afkathon.psst.model.DeductionItem;
import com.afkathon.psst.model.DocumentTable;
import com.afkathon.psst.model.ImprovementSuggestion;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.PsstSubsection;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SlotStatus;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.RubricSchema;
import com.afkathon.psst.service.HallucinationGuardService;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class GeminiAiEngine implements AiEngine {

    private static final Logger log = LoggerFactory.getLogger(GeminiAiEngine.class);

    private final GeminiApiClient geminiApiClient;
    private final PromptTemplates promptTemplates;
    private final AppProperties appProperties;
    private final HallucinationGuardService hallucinationGuardService;

    public GeminiAiEngine(
            GeminiApiClient geminiApiClient,
            PromptTemplates promptTemplates,
            AppProperties appProperties,
            HallucinationGuardService hallucinationGuardService
    ) {
        this.geminiApiClient = geminiApiClient;
        this.promptTemplates = promptTemplates;
        this.appProperties = appProperties;
        this.hallucinationGuardService = hallucinationGuardService;
    }

    @Override
    public String providerName() {
        return "gemini";
    }

    @Override
    public SlotExtractionDraft extractSlots(
            String idea,
            String targetProgram,
            String additionalContext,
            PsstSlotSchema schema
    ) {
        AppProperties.Gemini cfg = appProperties.getAi().getGemini();
        JsonNode root = geminiApiClient.generateJson(
                cfg.getModel(),
                promptTemplates.slotExtractionSystemPrompt(),
                promptTemplates.slotExtractionUserPrompt(idea, targetProgram, additionalContext, schema),
                cfg.getGenerationTemperature()
        );

        String projectTitle = textOrDefault(root, "projectTitle", "신규 창업 아이템 사업계획서");
        String ideaSummary = textOrDefault(root, "ideaSummary", idea);
        Map<String, ExtractedSlotValue> values = new LinkedHashMap<>();

        JsonNode slotsNode = root.path("slots");
        if (slotsNode.isArray()) {
            for (JsonNode s : slotsNode) {
                String slotId = s.path("slotId").asText("");
                if (slotId.isBlank()) continue;
                values.put(slotId, new ExtractedSlotValue(
                        parseSlotStatus(s.path("status").asText("NEEDS_USER_INPUT")),
                        s.path("content").asText(""),
                        parseBadge(s.path("confidenceBadge").asText("USER_INPUT_REQUIRED")),
                        s.path("followUpQuestion").asText(null),
                        s.path("recommendedSearchQuery").asText(null)
                ));
            }
        }
        return new SlotExtractionDraft(projectTitle, ideaSummary, values);
    }

    @Override
    public SlotChatUpdate processSlotChat(
            String idea,
            List<SlotItem> currentSlots,
            List<ChatMessage> chatHistory,
            String userMessage,
            String targetSlotId,
            PsstSlotSchema schema
    ) {
        AppProperties.Gemini cfg = appProperties.getAi().getGemini();
        JsonNode root = geminiApiClient.generateJson(
                cfg.getModel(),
                promptTemplates.slotChatSystemPrompt(),
                promptTemplates.slotChatUserPrompt(idea, currentSlots, chatHistory, userMessage, targetSlotId),
                cfg.getGenerationTemperature()
        );

        String assistantMessage = textOrDefault(root, "assistantMessage", "답변 내용을 관련 PSST 슬롯에 반영했습니다.");
        Map<String, ExtractedSlotValue> updates = new LinkedHashMap<>();
        JsonNode updatesNode = root.path("updates");
        if (updatesNode.isArray()) {
            for (JsonNode u : updatesNode) {
                String slotId = u.path("slotId").asText("");
                if (slotId.isBlank()) continue;
                updates.put(slotId, new ExtractedSlotValue(
                        parseSlotStatus(u.path("status").asText("FILLED")),
                        u.path("content").asText(""),
                        parseBadge(u.path("confidenceBadge").asText("USER_PROVIDED")),
                        u.path("followUpQuestion").asText(null),
                        null
                ));
            }
        }
        return new SlotChatUpdate(assistantMessage, updates);
    }

    @Override
    public RawResearchResult researchSlot(
            String idea,
            PsstSlotSchema.SlotDefinition slotDef,
            List<SlotItem> currentSlots,
            String query
    ) {
        AppProperties.Gemini cfg = appProperties.getAi().getGemini();
        try {
            GeminiApiClient.GroundedResponse grounded = geminiApiClient.generateWithGoogleSearch(
                    cfg.getResearchModel(),
                    promptTemplates.researchSystemPrompt(),
                    promptTemplates.researchUserPrompt(idea, slotDef, query),
                    0.2
            );

            // NFR-002: 오직 Gemini Google Search groundingMetadata.groundingChunks에 실제 반환된 URL만 신뢰
            List<SourceCitation> groundedCitations = grounded.citations();
            Map<String, SourceCitation> groundedByUrl = new LinkedHashMap<>();
            for (SourceCitation c : groundedCitations) {
                if (c != null && c.url() != null) {
                    groundedByUrl.put(c.url(), c);
                }
            }
            List<SlotResearchResponse.ResearchFinding> findings = new ArrayList<>();
            String summary = "";

            if (grounded.json() != null && grounded.json().isObject()) {
                JsonNode root = grounded.json();
                summary = root.path("summary").asText("");
                JsonNode fNode = root.path("findings");
                if (fNode.isArray()) {
                    for (JsonNode item : fNode) {
                        String statement = item.path("statement").asText("");
                        if (statement.isBlank()) continue;
                        ConfidenceBadge requestedBadge = parseBadge(item.path("badge").asText("VERIFIED_SOURCE"));
                        String validUrl = hallucinationGuardService.sanitizeHttpUrl(item.path("sourceUrl").asText(null));
                        SourceCitation matchedGrounded = (validUrl != null) ? groundedByUrl.get(validUrl) : null;

                        if (matchedGrounded != null) {
                            ConfidenceBadge effectiveBadge = requestedBadge == ConfidenceBadge.ESTIMATED
                                    ? ConfidenceBadge.ESTIMATED
                                    : ConfidenceBadge.VERIFIED_SOURCE;
                            findings.add(new SlotResearchResponse.ResearchFinding(
                                    statement,
                                    effectiveBadge,
                                    effectiveBadge.getLabel(),
                                    matchedGrounded.url(),
                                    matchedGrounded.title()
                            ));
                        } else {
                            // 모델이 임의로 작성한 URL은 절대 [출처 확인됨]이나 인용 목록으로 승격하지 않음
                            findings.add(new SlotResearchResponse.ResearchFinding(
                                    statement,
                                    ConfidenceBadge.ESTIMATED,
                                    ConfidenceBadge.ESTIMATED.getLabel(),
                                    null,
                                    null
                            ));
                        }
                    }
                }
            } else {
                summary = grounded.text();
            }

            String effectiveQuery = !grounded.searchQueries().isEmpty() ? grounded.searchQueries().getFirst() : query;
            return new RawResearchResult(!groundedCitations.isEmpty(), effectiveQuery, summary, findings, groundedCitations);
        } catch (Exception ex) {
            log.warn("Gemini Google Search Grounding failed for slot {}: {}", slotDef.slotId(), ex.getMessage());
            return new RawResearchResult(false, query, "", List.of(), List.of());
        }
    }

    @Override
    public PsstSection generateSection(
            SectionCode sectionCode,
            String projectTitle,
            String targetProgram,
            String idea,
            List<SlotItem> sectionSlots,
            PsstSlotSchema schema
    ) {
        AppProperties.Gemini cfg = appProperties.getAi().getGemini();
        PsstSlotSchema.SectionDefinition secDef = schema.sections().stream()
                .filter(s -> s.id() == sectionCode)
                .findFirst()
                .orElse(new PsstSlotSchema.SectionDefinition(sectionCode, sectionCode.name(), sectionCode.getDefaultTitle(), "", List.of()));

        JsonNode root = geminiApiClient.generateJson(
                cfg.getModel(),
                promptTemplates.sectionGenerateSystemPrompt(),
                promptTemplates.sectionGenerateUserPrompt(sectionCode, projectTitle, targetProgram, idea, sectionSlots, secDef),
                cfg.getGenerationTemperature()
        );

        return parseSectionNode(sectionCode, sectionCode.getDefaultTitle(), root, sectionSlots);
    }

    @Override
    public RawEvaluationDraft evaluateDocument(PsstDocument document, RubricSchema rubric) {
        AppProperties.Gemini cfg = appProperties.getAi().getGemini();
        JsonNode root = geminiApiClient.generateJson(
                cfg.getEvaluationModel(),
                promptTemplates.evaluationSystemPrompt(),
                promptTemplates.evaluationUserPrompt(document, rubric),
                cfg.getEvaluationTemperature()
        );

        String overallFeedback = textOrDefault(root, "overallFeedback", "PSST 구조와 100점 채점표 기준 평가가 완료되었습니다.");
        JsonNode qualNode = root.path("qualitativeFeedback");
        String strengthsSummary = textOrDefault(qualNode, "strengths", "핵심 문제 인식과 솔루션 방향성이 제시되어 있습니다.");
        String weaknessesSummary = textOrDefault(qualNode, "weaknesses", "감점 항목의 정량 근거 및 실행 세부 계획을 보강하세요.");
        String narrativeAdvice = textOrDefault(qualNode, "narrativeAdvice", "추상적 수식어를 줄이고 현장 근거·정량 KPI 중심으로 문장을 압축하세요.");

        List<RubricSchema.CriterionView> criteria = rubric.allCriteria();
        List<CriterionEvaluation> evaluations = new ArrayList<>();
        JsonNode itemsNode = root.path("items");

        if (itemsNode.isArray()) {
            for (JsonNode item : itemsNode) {
                String criterionId = item.path("criterionId").asText("");
                RubricSchema.CriterionView def = criteria.stream()
                        .filter(c -> c.criterionId().equals(criterionId))
                        .findFirst()
                        .orElse(null);
                if (def == null) continue;

                int rawScore = item.path("score").asInt(def.maxScore() / 2);
                int clamped = Math.max(0, Math.min(def.maxScore(), rawScore));

                List<String> strengths = readStringList(item.path("strengths"));
                List<DeductionItem> deductions = new ArrayList<>();
                JsonNode dedNode = item.path("deductions");
                if (dedNode.isArray()) {
                    for (JsonNode d : dedNode) {
                        deductions.add(new DeductionItem(
                                d.path("quote").asText(""),
                                parseSectionCode(d.path("sectionCode").asText(def.primarySectionCode().name()), def.primarySectionCode()),
                                d.path("subsectionId").asText(null),
                                d.path("reason").asText("")
                        ));
                    }
                }

                List<ImprovementSuggestion> suggestions = new ArrayList<>();
                JsonNode sugNode = item.path("suggestions");
                int sIdx = 1;
                if (sugNode.isArray()) {
                    for (JsonNode s : sugNode) {
                        suggestions.add(new ImprovementSuggestion(
                                textOrDefault(s, "suggestionId", criterionId.toLowerCase() + "-sug-" + sIdx++),
                                criterionId,
                                parseSectionCode(s.path("targetSectionCode").asText(def.primarySectionCode().name()), def.primarySectionCode()),
                                s.path("targetSubsectionId").asText(null),
                                textOrDefault(s, "title", def.name() + " 보강 제안"),
                                textOrDefault(s, "description", "구체적인 근거와 정량 지표를 추가해 완성도를 높이세요."),
                                Math.max(1, Math.min(Math.max(1, def.maxScore() - clamped), s.path("expectedScoreGain").asInt(2))),
                                textOrDefault(s, "actionPrompt", s.path("description").asText("해당 항목의 근거와 구체성을 보강해 주세요."))
                        ));
                    }
                }

                evaluations.add(new CriterionEvaluation(
                        def.criterionId(),
                        def.categoryId(),
                        def.categoryName(),
                        def.primarySectionCode(),
                        def.mappedSections(),
                        def.mappedSlots(),
                        def.name(),
                        def.maxScore(),
                        clamped,
                        def.maxScore() - clamped,
                        strengths,
                        deductions,
                        suggestions
                ));
            }
        }

        return new RawEvaluationDraft(overallFeedback, strengthsSummary, weaknessesSummary, narrativeAdvice, evaluations);
    }

    @Override
    public SectionImprovementDraft improveSection(
            PsstDocument document,
            SectionCode targetSectionCode,
            String instruction,
            String suggestionContext,
            List<ChatMessage> chatHistory
    ) {
        AppProperties.Gemini cfg = appProperties.getAi().getGemini();
        PsstSection target = document.sections().stream()
                .filter(s -> s.sectionCode() == targetSectionCode)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Target section not found: " + targetSectionCode));

        JsonNode root = geminiApiClient.generateJson(
                cfg.getModel(),
                promptTemplates.improveSectionSystemPrompt(),
                promptTemplates.improveSectionUserPrompt(document, target, instruction, suggestionContext, chatHistory),
                cfg.getGenerationTemperature()
        );

        String assistantMessage = textOrDefault(root, "assistantMessage", target.sectionTitle() + " 섹션의 개선 사항을 반영했습니다.");
        String changeSummary = textOrDefault(root, "changeSummary", "요청하신 보완 내용을 대상 섹션에 반영했습니다.");
        JsonNode updatedSecNode = root.path("updatedSection");
        PsstSection updatedSection = parseSectionNode(targetSectionCode, target.sectionTitle(), updatedSecNode, List.of());

        List<PsstSubsection> preservedSubsections = new ArrayList<>();
        for (int i = 0; i < updatedSection.subsections().size(); i++) {
            PsstSubsection sub = updatedSection.subsections().get(i);
            PsstSubsection oldSub = i < target.subsections().size() ? target.subsections().get(i) : null;
            List<SourceCitation> citations = !sub.citations().isEmpty()
                    ? sub.citations()
                    : (oldSub != null ? oldSub.citations() : List.of());
            List<ConfidenceBadge> badges = !sub.confidenceBadges().isEmpty()
                    ? sub.confidenceBadges()
                    : (oldSub != null ? oldSub.confidenceBadges() : List.of());
            preservedSubsections.add(new PsstSubsection(
                    sub.subsectionId(),
                    sub.title(),
                    sub.paragraphs(),
                    sub.bullets(),
                    sub.tables(),
                    !sub.sourceSlotIds().isEmpty() ? sub.sourceSlotIds() : (oldSub != null ? oldSub.sourceSlotIds() : List.of()),
                    badges,
                    citations,
                    containsMissingMarker(sub)
            ));
        }

        PsstSection normalized = new PsstSection(
                targetSectionCode,
                updatedSection.sectionTitle(),
                updatedSection.summary(),
                preservedSubsections,
                "",
                ""
        );

        return new SectionImprovementDraft(assistantMessage, changeSummary, normalized);
    }

    private PsstSection parseSectionNode(
            SectionCode sectionCode,
            String fallbackTitle,
            JsonNode root,
            List<SlotItem> sectionSlots
    ) {
        String title = textOrDefault(root, "sectionTitle", fallbackTitle);
        String summary = textOrDefault(root, "summary", "");
        Map<String, SlotItem> slotMap = new LinkedHashMap<>();
        for (SlotItem slot : sectionSlots) {
            slotMap.put(slot.slotId(), slot);
        }

        List<PsstSubsection> subsections = new ArrayList<>();
        JsonNode subsNode = root.path("subsections");
        int idx = 1;
        if (subsNode.isArray()) {
            for (JsonNode sub : subsNode) {
                String subId = textOrDefault(sub, "subsectionId", sectionCode.name() + "-" + idx++);
                String subTitle = textOrDefault(sub, "title", title + " 세부 항목");
                List<String> paragraphs = readStringList(sub.path("paragraphs"));
                List<String> bullets = readStringList(sub.path("bullets"));
                List<DocumentTable> tables = readTables(sub.path("tables"));
                List<String> sourceSlotIds = readStringList(sub.path("sourceSlotIds"));

                List<SourceCitation> citations = new ArrayList<>();
                List<ConfidenceBadge> badges = new ArrayList<>();
                for (String sid : sourceSlotIds) {
                    SlotItem slot = slotMap.get(sid);
                    if (slot != null) {
                        citations.addAll(slot.citations());
                        if (slot.confidenceBadge() != null && !badges.contains(slot.confidenceBadge())) {
                            badges.add(slot.confidenceBadge());
                        }
                    }
                }
                List<SourceCitation> cleanCitations = hallucinationGuardService.sanitizeAndDeduplicateCitations(citations);
                boolean hasMissing = sub.path("hasMissingInputs").asBoolean(false)
                        || textListContainsMarker(paragraphs)
                        || textListContainsMarker(bullets)
                        || tableListContainsMarker(tables);

                subsections.add(new PsstSubsection(
                        subId, subTitle, paragraphs, bullets, tables, sourceSlotIds, badges, cleanCitations, hasMissing
                ));
            }
        }

        return new PsstSection(sectionCode, title, summary, subsections, "", "");
    }

    private List<DocumentTable> readTables(JsonNode tablesNode) {
        List<DocumentTable> result = new ArrayList<>();
        if (!tablesNode.isArray()) return result;
        for (JsonNode t : tablesNode) {
            String caption = t.path("caption").asText("");
            List<String> headers = readStringList(t.path("headers"));
            List<List<String>> rows = new ArrayList<>();
            JsonNode rowsNode = t.path("rows");
            if (rowsNode.isArray()) {
                for (JsonNode r : rowsNode) {
                    rows.add(readStringList(r));
                }
            }
            if (!headers.isEmpty() || !rows.isEmpty()) {
                result.add(new DocumentTable(caption, headers, rows));
            }
        }
        return result;
    }

    private List<String> readStringList(JsonNode arrayNode) {
        List<String> list = new ArrayList<>();
        if (arrayNode != null && arrayNode.isArray()) {
            for (JsonNode n : arrayNode) {
                String v = n.asText("");
                if (!v.isBlank()) list.add(v);
            }
        }
        return list;
    }

    private boolean containsMissingMarker(PsstSubsection sub) {
        return textListContainsMarker(sub.paragraphs())
                || textListContainsMarker(sub.bullets())
                || tableListContainsMarker(sub.tables());
    }

    private boolean textListContainsMarker(List<String> texts) {
        return texts.stream().anyMatch(t -> t != null && t.contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER));
    }

    private boolean tableListContainsMarker(List<DocumentTable> tables) {
        return tables.stream().anyMatch(t -> t.rows().stream()
                .flatMap(List::stream)
                .anyMatch(cell -> cell != null && cell.contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER)));
    }

    private String textOrDefault(JsonNode node, String field, String defaultValue) {
        if (node == null) return defaultValue;
        String val = node.path(field).asText("");
        return val.isBlank() ? defaultValue : val;
    }

    private SlotStatus parseSlotStatus(String value) {
        try {
            return SlotStatus.valueOf(value.trim().toUpperCase());
        } catch (Exception e) {
            return SlotStatus.NEEDS_USER_INPUT;
        }
    }

    private ConfidenceBadge parseBadge(String value) {
        try {
            return ConfidenceBadge.valueOf(value.trim().toUpperCase());
        } catch (Exception e) {
            return ConfidenceBadge.ESTIMATED;
        }
    }

    private SectionCode parseSectionCode(String value, SectionCode fallback) {
        try {
            return SectionCode.valueOf(value.trim().toUpperCase());
        } catch (Exception e) {
            return fallback;
        }
    }
}
