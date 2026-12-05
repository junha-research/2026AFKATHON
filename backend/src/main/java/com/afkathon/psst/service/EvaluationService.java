package com.afkathon.psst.service;

import com.afkathon.psst.dto.EvaluateRequest;
import com.afkathon.psst.dto.EvaluateResponse;
import com.afkathon.psst.model.CriterionEvaluation;
import com.afkathon.psst.model.DeductionItem;
import com.afkathon.psst.model.EvaluationResult;
import com.afkathon.psst.model.ImprovementSuggestion;
import com.afkathon.psst.model.ItemScoreDelta;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.PsstSection;
import com.afkathon.psst.model.PsstSubsection;
import com.afkathon.psst.model.ScoreComparison;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.schema.RubricSchema;
import com.afkathon.psst.schema.SchemaRegistry;
import com.afkathon.psst.service.ai.AiEngine;
import com.afkathon.psst.service.ai.AiEngineRouter;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class EvaluationService {

    private final SchemaRegistry schemaRegistry;
    private final AiEngineRouter aiEngineRouter;

    public EvaluationService(SchemaRegistry schemaRegistry, AiEngineRouter aiEngineRouter) {
        this.schemaRegistry = schemaRegistry;
        this.aiEngineRouter = aiEngineRouter;
    }

    public EvaluateResponse evaluate(EvaluateRequest request) {
        long startNanos = System.nanoTime();
        AiEngine engine = aiEngineRouter.resolve();
        EvaluationResult result = evaluateInternal(request.document(), request.previousEvaluation(), engine);
        long elapsedMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
        return new EvaluateResponse(result, engine.providerName(), elapsedMs);
    }

    public EvaluationResult evaluateInternal(PsstDocument document, EvaluationResult previousEvaluation) {
        return evaluateInternal(document, previousEvaluation, aiEngineRouter.resolve());
    }

    private EvaluationResult evaluateInternal(
            PsstDocument document,
            EvaluationResult previousEvaluation,
            AiEngine engine
    ) {
        RubricSchema rubric = schemaRegistry.getRubricSchema();
        AiEngine.RawEvaluationDraft draft = engine.evaluateDocument(document, rubric);

        Map<String, CriterionEvaluation> rawById = new LinkedHashMap<>();
        if (draft != null && draft.items() != null) {
            for (CriterionEvaluation item : draft.items()) {
                if (item != null && hasText(item.criterionId())) {
                    rawById.putIfAbsent(item.criterionId(), item);
                }
            }
        }

        List<CriterionEvaluation> normalizedItems = new ArrayList<>();
        for (RubricSchema.CriterionView def : schemaRegistry.getAllCriteria()) {
            CriterionEvaluation raw = rawById.get(def.criterionId());
            normalizedItems.add(normalizeCriterion(def, raw, document));
        }

        int totalScore = normalizedItems.stream().mapToInt(CriterionEvaluation::score).sum();
        int maxTotalScore = rubric.maxTotalScore();
        String grade = schemaRegistry.resolveTier(totalScore).label();

        List<EvaluationResult.CategoryScoreSummary> categorySummaries = new ArrayList<>();
        for (RubricSchema.CategoryDefinition cat : rubric.categories()) {
            int catScore = normalizedItems.stream()
                    .filter(item -> cat.id().equals(item.categoryId()))
                    .mapToInt(CriterionEvaluation::score)
                    .sum();
            categorySummaries.add(new EvaluationResult.CategoryScoreSummary(
                    cat.id(),
                    cat.name(),
                    catScore,
                    cat.maxScore()
            ));
        }

        String overallFeedback = (draft != null && hasText(draft.overallFeedback()))
                ? draft.overallFeedback().trim()
                : "승인된 " + maxTotalScore + "점 심사 채점표(4대 영역·8개 항목) 기준 총 " + totalScore + "점(" + grade + ")으로 평가되었습니다.";

        String strengthsSummary = (draft != null && hasText(draft.strengthsSummary()))
                ? draft.strengthsSummary().trim()
                : buildFallbackStrengthsSummary(normalizedItems);

        String weaknessesSummary = (draft != null && hasText(draft.weaknessesSummary()))
                ? draft.weaknessesSummary().trim()
                : buildFallbackWeaknessesSummary(normalizedItems);

        String narrativeAdvice = (draft != null && hasText(draft.narrativeAdvice()))
                ? draft.narrativeAdvice().trim()
                : "추상적 수식어를 줄이고 고객 문제 수치 → 기술 파이프라인 → 실증/KPI → 반복 매출 구조 순서로 명쾌하게 서술하세요.";

        EvaluationResult.QualitativeFeedback qualitativeFeedback = new EvaluationResult.QualitativeFeedback(
                strengthsSummary,
                weaknessesSummary,
                narrativeAdvice
        );

        ScoreComparison comparison = buildScoreComparison(previousEvaluation, normalizedItems, totalScore);

        return new EvaluationResult(
                "eval-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8),
                Instant.now().toString(),
                rubric.schemaVersion(),
                totalScore,
                maxTotalScore,
                grade,
                overallFeedback,
                qualitativeFeedback,
                List.copyOf(categorySummaries),
                List.copyOf(normalizedItems),
                comparison
        );
    }

    private CriterionEvaluation normalizeCriterion(
            RubricSchema.CriterionView def,
            CriterionEvaluation raw,
            PsstDocument document
    ) {
        int maxScore = def.maxScore();
        int rawScore = (raw != null) ? raw.score() : Math.max(1, (int) Math.round(maxScore * 0.5));
        int clampedScore = Math.max(0, Math.min(maxScore, rawScore));
        int deductedScore = maxScore - clampedScore;

        List<String> strengths = (raw != null && raw.strengths() != null && !raw.strengths().isEmpty())
                ? raw.strengths().stream().filter(this::hasText).toList()
                : List.of(def.name() + " 항목의 기본 방향성이 제시되어 있습니다.");
        if (strengths.isEmpty()) {
            strengths = List.of(def.name() + " 항목의 기본 방향성이 제시되어 있습니다.");
        }

        SectionCode primarySection = (raw != null && raw.sectionCode() != null)
                ? raw.sectionCode()
                : def.primarySectionCode();
        String defaultSubsectionId = !def.mappedSlots().isEmpty() ? def.mappedSlots().getFirst() : primarySection.name();

        List<DeductionItem> deductions = new ArrayList<>();
        if (raw != null && raw.deductions() != null) {
            for (DeductionItem d : raw.deductions()) {
                if (d == null || !hasText(d.reason())) {
                    continue;
                }
                SectionCode sec = d.sectionCode() != null ? d.sectionCode() : primarySection;
                String subId = hasText(d.subsectionId()) ? d.subsectionId().trim() : defaultSubsectionId;
                String quote = hasText(d.quote()) ? d.quote().trim() : extractQuote(document, sec, subId);
                deductions.add(new DeductionItem(quote, sec, subId, d.reason().trim()));
            }
        }

        List<ImprovementSuggestion> suggestions = new ArrayList<>();
        if (raw != null && raw.suggestions() != null) {
            int idx = 1;
            for (ImprovementSuggestion s : raw.suggestions()) {
                if (s == null || (!hasText(s.title()) && !hasText(s.description()))) {
                    continue;
                }
                SectionCode targetSec = s.targetSectionCode() != null ? s.targetSectionCode() : primarySection;
                String targetSub = hasText(s.targetSubsectionId()) ? s.targetSubsectionId().trim() : defaultSubsectionId;
                String sugId = hasText(s.suggestionId())
                        ? s.suggestionId().trim()
                        : "sug-" + def.criterionId().toLowerCase() + "-" + idx;
                idx++;
                String title = hasText(s.title()) ? s.title().trim() : def.name() + " 감점 요인 보완";
                String desc = hasText(s.description()) ? s.description().trim() : "정량 근거와 실행 세부 계획을 보강하세요.";
                int maxGain = Math.max(1, deductedScore);
                int gain = Math.max(1, Math.min(maxGain, s.expectedScoreGain() > 0 ? s.expectedScoreGain() : Math.min(2, maxGain)));
                String prompt = hasText(s.actionPrompt()) ? s.actionPrompt().trim() : desc;

                suggestions.add(new ImprovementSuggestion(
                        sugId,
                        def.criterionId(),
                        targetSec,
                        targetSub,
                        title,
                        desc,
                        gain,
                        prompt
                ));
            }
        }

        // 만점 항목에는 감점 근거·개선 제안을 비워 정합성 유지
        if (deductedScore == 0) {
            deductions.clear();
            suggestions.clear();
        }

        // FR-005 Rule: 감점이 있는 항목은 반드시 >= 1개의 감점 근거와 >= 1개의 실행 가능한 개선 제안 포함
        if (deductedScore > 0) {
            if (deductions.isEmpty()) {
                String pattern = !def.commonDeductionPatterns().isEmpty()
                        ? def.commonDeductionPatterns().getFirst()
                        : "정량 근거 및 실행 계획 구체성 보강 필요";
                deductions.add(new DeductionItem(
                        extractQuote(document, primarySection, defaultSubsectionId),
                        primarySection,
                        defaultSubsectionId,
                        pattern
                ));
            }
            if (suggestions.isEmpty()) {
                String checkpoint = !def.checkpoints().isEmpty()
                        ? def.checkpoints().getFirst()
                        : def.name() + " 핵심 지표";
                int gain = Math.max(1, Math.min(deductedScore, (int) Math.ceil(deductedScore * 0.6)));
                suggestions.add(new ImprovementSuggestion(
                        "sug-" + def.criterionId().toLowerCase(),
                        def.criterionId(),
                        primarySection,
                        defaultSubsectionId,
                        def.name() + " 정량 근거 보완",
                        defaultSubsectionId + " 구간에 " + checkpoint + " 관련 정량 지표와 산출 근거를 보강합니다.",
                        gain,
                        def.name() + " 기준(" + String.join(" / ", def.checkpoints()) + ")을 충족하도록 "
                                + defaultSubsectionId + " 섹션의 정량 수치와 실행 계획을 보강해 주세요."
                ));
            }
        }

        return new CriterionEvaluation(
                def.criterionId(),
                def.categoryId(),
                def.categoryName(),
                primarySection,
                def.mappedSections(),
                def.mappedSlots(),
                def.name(),
                maxScore,
                clampedScore,
                deductedScore,
                List.copyOf(strengths),
                List.copyOf(deductions),
                List.copyOf(suggestions)
        );
    }

    private ScoreComparison buildScoreComparison(
            EvaluationResult previousEvaluation,
            List<CriterionEvaluation> currentItems,
            int currentTotalScore
    ) {
        if (previousEvaluation == null) {
            return null;
        }
        Map<String, CriterionEvaluation> prevById = new LinkedHashMap<>();
        if (previousEvaluation.items() != null) {
            for (CriterionEvaluation prev : previousEvaluation.items()) {
                if (prev != null && hasText(prev.criterionId())) {
                    prevById.put(prev.criterionId(), prev);
                }
            }
        }

        List<ItemScoreDelta> itemDeltas = new ArrayList<>(currentItems.size());
        for (CriterionEvaluation curr : currentItems) {
            CriterionEvaluation prev = prevById.get(curr.criterionId());
            int before = prev != null ? prev.score() : curr.score();
            int after = curr.score();
            itemDeltas.add(new ItemScoreDelta(
                    curr.criterionId(),
                    curr.criterionName(),
                    before,
                    after,
                    after - before
            ));
        }

        int beforeTotal = previousEvaluation.totalScore();
        return new ScoreComparison(
                beforeTotal,
                currentTotalScore,
                currentTotalScore - beforeTotal,
                List.copyOf(itemDeltas)
        );
    }

    private String extractQuote(PsstDocument document, SectionCode secCode, String subsectionId) {
        if (document == null || document.sections() == null) {
            return "(해당 섹션 본문 근거 확인 필요)";
        }
        PsstSection section = document.sections().stream()
                .filter(s -> s != null && s.sectionCode() == secCode)
                .findFirst()
                .orElse(null);
        if (section == null) {
            return "(해당 섹션 본문 근거 확인 필요)";
        }
        if (section.subsections() != null) {
            PsstSubsection sub = section.subsections().stream()
                    .filter(s -> s != null && subsectionId != null && subsectionId.equals(s.subsectionId()))
                    .findFirst()
                    .orElse(section.subsections().isEmpty() ? null : section.subsections().getFirst());
            if (sub != null) {
                for (String p : sub.paragraphs()) {
                    if (hasText(p) && p.contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER)) {
                        return truncate(p, 110);
                    }
                }
                if (!sub.paragraphs().isEmpty() && hasText(sub.paragraphs().getFirst())) {
                    return truncate(sub.paragraphs().getFirst(), 110);
                }
                if (!sub.bullets().isEmpty() && hasText(sub.bullets().getFirst())) {
                    return truncate(sub.bullets().getFirst(), 110);
                }
            }
        }
        return hasText(section.summary()) ? truncate(section.summary(), 110) : "(해당 섹션 본문 근거 부족)";
    }

    private String buildFallbackStrengthsSummary(List<CriterionEvaluation> items) {
        List<String> top = items.stream()
                .filter(i -> i.score() >= Math.round(i.maxScore() * 0.7))
                .map(i -> i.criterionName() + "(" + i.score() + "/" + i.maxScore() + ")")
                .toList();
        return top.isEmpty()
                ? "PSST 4대 영역의 기본 논리 구조가 갖추어져 있습니다."
                : "강점 항목: " + String.join(", ", top);
    }

    private String buildFallbackWeaknessesSummary(List<CriterionEvaluation> items) {
        List<String> weak = items.stream()
                .filter(i -> i.deductedScore() > 0)
                .sorted((a, b) -> Integer.compare(b.deductedScore(), a.deductedScore()))
                .limit(3)
                .map(i -> i.criterionName() + "(-" + i.deductedScore() + "점)")
                .toList();
        return weak.isEmpty()
                ? "주요 감점 요인이 해소되었습니다."
                : "우선 보완 항목: " + String.join(", ", weak);
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() <= maxLen ? t : t.substring(0, maxLen) + "...";
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
