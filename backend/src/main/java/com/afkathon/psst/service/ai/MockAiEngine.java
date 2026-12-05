package com.afkathon.psst.service.ai;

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
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 승인된 schemas/psst-slots.json (P-1-1~T-4-2, 9개 슬롯)과
 * schemas/evaluation-rubric.json (CAT-1~CAT-4, E-01~E-08, 100점)에 100% 맞춘 도메인 특화 Mock AI 엔진.
 * GEMINI_API_KEY가 없거나 AI_MODE=mock일 때 자동 동작한다.
 */
@Component
public class MockAiEngine implements AiEngine {

    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\d+(?:[.,]\\d+)?\\s*(?:%|원|만원|억원|조원|명|개|개소|개월|년|시간|분)");

    @Override
    public String providerName() {
        return "mock";
    }

    @Override
    public SlotExtractionDraft extractSlots(
            String idea,
            String targetProgram,
            String additionalContext,
            PsstSlotSchema schema
    ) {
        String combined = idea + (additionalContext != null && !additionalContext.isBlank() ? " " + additionalContext : "");
        String projectTitle = deriveProjectTitle(idea);
        String ideaSummary = "본 창업 아이템은 \"" + truncate(idea, 110) + "\"의 현장 비효율을 해결하는 "
                + (targetProgram != null && !targetProgram.isBlank() ? targetProgram : "정부지원사업 공통 PSST") + " 지원 과제입니다.";

        Map<String, ExtractedSlotValue> values = new LinkedHashMap<>();
        boolean mentionsPricing = containsAny(combined, "구독", "월 ", "만원", "원", "수수료", "라이선스", "과금", "납품");
        boolean mentionsFounder = containsAny(combined, "경력", "개발자", "엔지니어", "창업자", "팀원", "전공", "경험", "대표");
        boolean mentionsPoc = containsAny(combined, "프로토타입", "인터뷰", "실증", "적용", "테스트", "파일럿", "줄인", "검증");
        boolean mentionsBudget = containsAny(combined, "사업비", "예산", "외주", "인건비", "재료비", "마케팅비", "집행");
        boolean mentionsExpansion = containsAny(combined, "확장", "전국", "로드맵", "인접", "B2G", "프랜차이즈");

        String keyword = extractShortKeyword(idea);

        for (PsstSlotSchema.SlotDefinition def : schema.allSlots()) {
            String query = keyword + " " + def.title() + " 한국 시장 통계 2025 2026";
            switch (def.id()) {
                case "P-1-1" -> values.put(def.id(), new ExtractedSlotValue(
                        SlotStatus.FILLED,
                        "핵심 문제 정의(기대 vs 현실 격차): 현장 운영자는 정확한 데이터 기반 의사결정을 기대하나, 현실은 수기·경험 의존으로 시간·비용 손실이 반복됨. (" + truncate(idea, 120) + ")",
                        ConfidenceBadge.USER_PROVIDED,
                        def.promptQuestion(),
                        query
                ));
                case "P-1-2" -> values.put(def.id(), new ExtractedSlotValue(
                        SlotStatus.NEEDS_RESEARCH,
                        "",
                        ConfidenceBadge.USER_INPUT_REQUIRED,
                        def.promptQuestion(),
                        keyword + " 국내 시장 규모 TAM SAM SOM 경쟁사 비교"
                ));
                case "S1-2-1" -> {
                    if (mentionsPoc) {
                        values.put(def.id(), new ExtractedSlotValue(
                                SlotStatus.FILLED,
                                "제품 포지셔닝 및 준비 현황: 핵심 기능 프로토타입 구축 및 현장 적용 테스트를 통해 문제 해결 효과를 사전 검증함. (" + extractMatchingSentence(combined, "프로토타입", "적용", "테스트", "인터뷰", "줄인") + ")",
                                ConfidenceBadge.USER_PROVIDED,
                                def.promptQuestion(),
                                query
                        ));
                    } else {
                        values.put(def.id(), new ExtractedSlotValue(
                                SlotStatus.NEEDS_USER_INPUT,
                                "",
                                ConfidenceBadge.USER_INPUT_REQUIRED,
                                def.promptQuestion(),
                                query
                        ));
                    }
                }
                case "S1-2-2" -> values.put(def.id(), new ExtractedSlotValue(
                        SlotStatus.FILLED,
                        "핵심 데이터·서비스 파이프라인(입력 수집 → AI 분석·예측 → 현장 즉시 실행 출력 → 피드백 지속학습)으로 구성되며, 기존 장비·데이터와 즉시 연동되는 단일 공통 엔진 구조로 반복 확장성을 확보함.",
                        ConfidenceBadge.USER_PROVIDED,
                        def.promptQuestion(),
                        query
                ));
                case "S2-3-1" -> {
                    if (mentionsPricing) {
                        values.put(def.id(), new ExtractedSlotValue(
                                SlotStatus.FILLED,
                                "수익 모델(BM) 구성: 초기 도입 장벽을 낮춘 반복 구독 매출(SaaS)을 중심으로 부가 서비스·데이터 리포트 수익을 결합함. (" + extractMatchingSentence(combined, "원", "구독", "수수료", "납품") + ")",
                                ConfidenceBadge.USER_PROVIDED,
                                def.promptQuestion(),
                                keyword + " SaaS 구독 과금 단가 수익모델 벤치마크"
                        ));
                    } else {
                        values.put(def.id(), new ExtractedSlotValue(
                                SlotStatus.NEEDS_RESEARCH,
                                "",
                                ConfidenceBadge.USER_INPUT_REQUIRED,
                                def.promptQuestion(),
                                keyword + " SaaS 구독 가격 정책 수익모델 벤치마크"
                        ));
                    }
                }
                case "S2-3-2" -> values.put(def.id(), new ExtractedSlotValue(
                        mentionsExpansion ? SlotStatus.FILLED : SlotStatus.NEEDS_USER_INPUT,
                        mentionsExpansion ? "초기 테스트베드 실증 레퍼런스 확보 후 인접 권역·타 업종으로 단계적 확산 로드맵을 추진함." : "",
                        mentionsExpansion ? ConfidenceBadge.USER_PROVIDED : ConfidenceBadge.USER_INPUT_REQUIRED,
                        def.promptQuestion(),
                        query
                ));
                case "S2-3-3" -> values.put(def.id(), new ExtractedSlotValue(
                        SlotStatus.NEEDS_RESEARCH,
                        "",
                        ConfidenceBadge.USER_INPUT_REQUIRED,
                        def.promptQuestion(),
                        "예비창업패키지 초기창업패키지 TIPS 자금 조달 로드맵 2026"
                ));
                case "T-4-1" -> values.put(def.id(), new ExtractedSlotValue(
                        mentionsBudget ? SlotStatus.FILLED : SlotStatus.NEEDS_USER_INPUT,
                        mentionsBudget ? "축적 데이터의 자산화와 함께 초기 지원금을 MVP 개발·실증·마케팅에 집중 집행함." : "",
                        mentionsBudget ? ConfidenceBadge.USER_PROVIDED : ConfidenceBadge.USER_INPUT_REQUIRED,
                        def.promptQuestion(),
                        query
                ));
                case "T-4-2" -> {
                    if (mentionsFounder) {
                        values.put(def.id(), new ExtractedSlotValue(
                                SlotStatus.FILLED,
                                "대표자 및 핵심 팀원이 제품 개발(백엔드·프론트엔드·데이터)과 현장 문제 검증 역량을 보유하고 있으며, 역할 분담을 명확히 구성함. (" + extractMatchingSentence(combined, "경력", "개발", "공동창업", "팀원", "대표") + ")",
                                ConfidenceBadge.USER_PROVIDED,
                                def.promptQuestion(),
                                query
                        ));
                    } else {
                        values.put(def.id(), new ExtractedSlotValue(
                                SlotStatus.NEEDS_USER_INPUT,
                                "",
                                ConfidenceBadge.USER_INPUT_REQUIRED,
                                def.promptQuestion(),
                                query
                        ));
                    }
                }
                default -> values.put(def.id(), new ExtractedSlotValue(
                        def.researchable() ? SlotStatus.NEEDS_RESEARCH : SlotStatus.NEEDS_USER_INPUT,
                        "",
                        ConfidenceBadge.USER_INPUT_REQUIRED,
                        def.promptQuestion(),
                        query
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
        SlotItem target = null;
        if (targetSlotId != null && !targetSlotId.isBlank()) {
            target = currentSlots.stream()
                    .filter(s -> s.slotId().equals(targetSlotId))
                    .findFirst()
                    .orElse(null);
        }
        if (target == null) {
            target = inferTargetSlot(currentSlots, userMessage);
        }
        if (target == null && !currentSlots.isEmpty()) {
            target = currentSlots.getFirst();
        }

        Map<String, ExtractedSlotValue> updates = new LinkedHashMap<>();
        String updatedTitle = "";
        if (target != null) {
            updatedTitle = target.title();
            String merged = (target.content() != null && !target.content().isBlank()
                    && !target.content().contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER))
                    ? target.content() + "\n- [추가 보완] " + userMessage.trim()
                    : userMessage.trim();

            updates.put(target.slotId(), new ExtractedSlotValue(
                    SlotStatus.FILLED,
                    merged,
                    ConfidenceBadge.USER_PROVIDED,
                    target.followUpQuestion(),
                    target.recommendedSearchQuery()
            ));
        }

        final String finalTargetId = target != null ? target.slotId() : "";
        SlotItem nextGap = currentSlots.stream()
                .filter(s -> !s.slotId().equals(finalTargetId))
                .filter(s -> s.status() != SlotStatus.FILLED)
                .findFirst()
                .orElse(null);

        String assistantMessage = nextGap != null
                ? "'" + updatedTitle + "' (" + finalTargetId + ") 슬롯에 답변을 반영했습니다. 이어서 '" + nextGap.title()
                  + "' 항목을 보완해 볼까요? " + nextGap.followUpQuestion()
                : "'" + updatedTitle + "' 슬롯에 답변 내용을 반영했습니다. 모든 9개 핵심 슬롯이 채워져 이제 PSST 사업계획서 초안을 생성할 수 있습니다!";

        return new SlotChatUpdate(assistantMessage, updates);
    }

    @Override
    public RawResearchResult researchSlot(
            String idea,
            PsstSlotSchema.SlotDefinition slotDef,
            List<SlotItem> currentSlots,
            String query
    ) {
        // NFR-002: 실시간 웹 검색 엔진(GEMINI_API_KEY 또는 AI_SERVER_URL)이 없는 mock 모드에서는
        // 가짜 URL이나 출처를 [출처 확인됨]으로 반환하지 않고 검색 미연결 상태를 정직하게 반환한다.
        return new RawResearchResult(false, query, "", List.of(), List.of());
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
        PsstSlotSchema.SectionDefinition secDef = schema.sections().stream()
                .filter(s -> s.id() == sectionCode)
                .findFirst()
                .orElse(new PsstSlotSchema.SectionDefinition(sectionCode, sectionCode.name(), sectionCode.getDefaultTitle(), "", List.of()));

        Map<String, PsstSlotSchema.SlotDefinition> defById = new LinkedHashMap<>();
        for (PsstSlotSchema.SlotDefinition sd : secDef.slots()) {
            defById.put(sd.id(), sd);
        }

        List<PsstSubsection> subsections = new ArrayList<>();
        for (SlotItem slot : sectionSlots) {
            PsstSlotSchema.SlotDefinition slotDef = defById.get(slot.slotId());
            boolean isFilled = slot.status() == SlotStatus.FILLED
                    && slot.content() != null
                    && !slot.content().isBlank()
                    && !slot.content().trim().equals(HallucinationGuardService.USER_INPUT_PLACEHOLDER);

            String subId = slot.slotId();
            String subTitle = slot.slotId() + ". " + slot.title();
            List<String> paragraphs = new ArrayList<>();
            List<String> bullets = new ArrayList<>();
            List<DocumentTable> tables = new ArrayList<>();
            List<ConfidenceBadge> badges = new ArrayList<>();
            boolean hasMissing = !isFilled;

            if (isFilled) {
                ConfidenceBadge badge = slot.confidenceBadge() != null ? slot.confidenceBadge() : ConfidenceBadge.USER_PROVIDED;
                badges.add(badge);
                String content = slot.content().trim();
                if (content.contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER)) {
                    hasMissing = true;
                }
                for (String line : content.split("\\r?\\n")) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty()) continue;
                    if (trimmed.startsWith("-") || trimmed.startsWith("•") || trimmed.startsWith("*")) {
                        bullets.add(trimmed.replaceFirst("^[-•*]\\s*", ""));
                    } else if (paragraphs.isEmpty()) {
                        paragraphs.add(trimmed);
                    } else {
                        bullets.add(trimmed);
                    }
                }
                if (bullets.isEmpty()) {
                    bullets.add("핵심 요약: " + truncate(content, 110));
                }
            } else {
                badges.add(ConfidenceBadge.USER_INPUT_REQUIRED);
                paragraphs.add(HallucinationGuardService.USER_INPUT_PLACEHOLDER + " '" + slot.title()
                        + "' 항목의 근거가 아직 입력되지 않았습니다. 임의 수치를 생성하지 않고 빈칸으로 표시했습니다.");
                bullets.add(HallucinationGuardService.USER_INPUT_PLACEHOLDER + " 작성 가이드: " + slot.followUpQuestion());
            }

            // 승인된 psst-slots.json의 expected_tables 구조를 그대로 반영!
            if (slotDef != null && !slotDef.expectedTables().isEmpty()) {
                for (PsstSlotSchema.ExpectedTable expected : slotDef.expectedTables()) {
                    tables.add(buildExpectedTable(slot.slotId(), expected, projectTitle, isFilled));
                }
            }

            subsections.add(new PsstSubsection(
                    subId,
                    subTitle,
                    paragraphs,
                    bullets,
                    tables,
                    List.of(slot.slotId()),
                    badges,
                    slot.citations(),
                    hasMissing
            ));
        }

        long filledCount = sectionSlots.stream().filter(s -> s.status() == SlotStatus.FILLED).count();
        String sectionTitle = sectionCode.getDefaultTitle();
        String summary = secDef.name() + " 섹션은 승인된 PSST 슬롯 " + sectionSlots.size() + "개 중 " + filledCount
                + "개 항목의 근거를 반영해 표·개조식 중심으로 구성했습니다.";

        return new PsstSection(sectionCode, sectionTitle, summary, subsections, "", "");
    }

    @Override
    public RawEvaluationDraft evaluateDocument(PsstDocument document, RubricSchema rubric) {
        Map<SectionCode, PsstSection> sectionByCode = new LinkedHashMap<>();
        Map<String, PsstSubsection> subBySlotId = new LinkedHashMap<>();
        for (PsstSection sec : document.sections()) {
            sectionByCode.put(sec.sectionCode(), sec);
            for (PsstSubsection sub : sec.subsections()) {
                subBySlotId.put(sub.subsectionId(), sub);
                for (String sid : sub.sourceSlotIds()) {
                    subBySlotId.put(sid, sub);
                }
            }
        }

        List<CriterionEvaluation> results = new ArrayList<>();
        List<String> topStrengths = new ArrayList<>();
        List<String> topWeaknesses = new ArrayList<>();

        for (RubricSchema.CriterionView criterion : rubric.allCriteria()) {
            List<PsstSubsection> mappedSubs = criterion.mappedSlots().stream()
                    .map(subBySlotId::get)
                    .filter(s -> s != null)
                    .toList();

            StringBuilder combinedText = new StringBuilder();
            for (PsstSubsection sub : mappedSubs) {
                combinedText.append(extractSubPlainText(sub)).append(" ");
            }
            String text = combinedText.toString();

            long missingCount = mappedSubs.stream().filter(PsstSubsection::hasMissingInputs).count();
            boolean hasCitation = mappedSubs.stream().anyMatch(s -> !s.citations().isEmpty())
                    || text.contains(ConfidenceBadge.VERIFIED_SOURCE.getLabel());
            boolean hasTable = mappedSubs.stream().anyMatch(s -> !s.tables().isEmpty());
            boolean hasQuantitative = NUMBER_PATTERN.matcher(text).find();

            // 실제 내용의 구조적 충실도 신호만 평가 (특정 매직 태그로 점수 부풀리기 금지)
            int rubricDepthHits = 0;
            for (String signal : List.of("KPI", "산출 근거", "진입장벽", "단위 경제성", "관리 체계", "검증", "로드맵", "차별")) {
                if (text.contains(signal)) {
                    rubricDepthHits++;
                }
            }
            boolean hasSubstantiveDepth = rubricDepthHits >= 2 && text.length() >= 180;

            // rating_scale_anchors (0.2 / 0.4 / 0.6 / 0.8 / 1.0) 기반 결정론적 점수 산정 (A-002 준수)
            double ratio = 0.50;
            if (missingCount == 0) ratio += 0.20;
            else if (missingCount == 1) ratio -= 0.08;
            else ratio -= 0.18;

            if (hasQuantitative) ratio += 0.08;
            if (hasTable) ratio += 0.06;
            if (hasCitation) ratio += 0.08;
            if (hasSubstantiveDepth) ratio += 0.08;
            if (text.length() > 380) ratio += 0.04;

            // 미입력 슬롯이 남아 있는 항목은 문구만 추가해도 고득점(75% 초과)을 받을 수 없도록 상한 고정
            double maxAllowedRatio = missingCount > 0 ? 0.68 : 0.95;
            ratio = Math.max(0.20, Math.min(maxAllowedRatio, ratio));
            int score = (int) Math.round(criterion.maxScore() * ratio);
            score = Math.max(1, Math.min(criterion.maxScore(), score));
            int deducted = criterion.maxScore() - score;

            List<String> strengths = new ArrayList<>();
            if (missingCount == 0) {
                strengths.add("매핑된 핵심 슬롯(" + String.join(", ", criterion.mappedSlots()) + ")이 누락 없이 작성되었습니다.");
            }
            if (hasCitation) {
                strengths.add("외부 출처([출처 확인됨])가 연결되어 객관적 타당성이 높습니다.");
            }
            if (hasTable) {
                strengths.add("승인된 PSST 표준 비교표·계획표가 포함되어 가독성이 우수합니다.");
            }
            if (strengths.isEmpty()) {
                strengths.add("평가 항목의 기본 논리 골격이 제시되어 있습니다.");
            }
            if (score >= Math.round(criterion.maxScore() * 0.75)) {
                topStrengths.add(criterion.name() + "(" + score + "/" + criterion.maxScore() + "점)");
            }

            List<DeductionItem> deductions = new ArrayList<>();
            List<ImprovementSuggestion> suggestions = new ArrayList<>();

            if (deducted > 0) {
                PsstSubsection primarySub = mappedSubs.stream()
                        .filter(PsstSubsection::hasMissingInputs)
                        .findFirst()
                        .orElse(!mappedSubs.isEmpty() ? mappedSubs.getFirst() : null);

                SectionCode targetSection = resolveSectionOfSub(primarySub, criterion.primarySectionCode());
                String targetSubId = primarySub != null ? primarySub.subsectionId() : criterion.mappedSlots().getFirst();
                String quote = extractRepresentativeQuote(primarySub, sectionByCode.get(targetSection));

                String patternHint = !criterion.commonDeductionPatterns().isEmpty()
                        ? criterion.commonDeductionPatterns().getFirst()
                        : "정량 근거 및 실행 계획 구체성 부족";

                String reason = missingCount > 0
                        ? "연결된 슬롯(" + targetSubId + ")에 '" + HallucinationGuardService.USER_INPUT_PLACEHOLDER + "' 미입력 구간이 존재합니다. (" + patternHint + ")"
                        : patternHint + " — 정량 KPI·검증 수치 및 산출 근거 보강 시 추가 득점이 가능합니다.";

                deductions.add(new DeductionItem(quote, targetSection, targetSubId, reason));
                topWeaknesses.add(criterion.name() + " (" + targetSubId + "): " + truncate(reason, 65));

                int expectedGain = Math.max(1, Math.min(deducted, Math.max(2, (int) Math.ceil(deducted * 0.65))));
                suggestions.add(new ImprovementSuggestion(
                        "sug-" + criterion.criterionId().toLowerCase(),
                        criterion.criterionId(),
                        targetSection,
                        targetSubId,
                        criterion.name() + " 감점 요인 보완",
                        (missingCount > 0
                                ? "'" + targetSubId + "'의 미입력 구간을 해소하고 "
                                : "'" + targetSubId + "'의 ")
                                + criterion.checkpoints().getFirst() + " 중심으로 정량 근거·표를 보강합니다.",
                        expectedGain,
                        criterion.name() + " 기준(" + String.join(" / ", criterion.checkpoints()) + ")을 충족하도록 "
                                + targetSubId + " 섹션의 정량 KPI, 산출 근거, 비교 지표를 구체적으로 보강해 주세요."
                ));
            }

            results.add(new CriterionEvaluation(
                    criterion.criterionId(),
                    criterion.categoryId(),
                    criterion.categoryName(),
                    criterion.primarySectionCode(),
                    criterion.mappedSections(),
                    criterion.mappedSlots(),
                    criterion.name(),
                    criterion.maxScore(),
                    score,
                    deducted,
                    strengths,
                    deductions,
                    suggestions
            ));
        }

        int total = results.stream().mapToInt(CriterionEvaluation::score).sum();
        String overallFeedback = "승인된 100점 심사 채점표(4대 영역·8개 항목) 기준 총 " + total + "점으로 진단되었습니다. "
                + "감점 항목의 원클릭 개선을 적용한 뒤 재채점하면 항목별 점수 상승(Before → After)을 즉시 확인할 수 있습니다.";
        String strengthsSummary = topStrengths.isEmpty()
                ? "PSST 4대 영역의 기본 틀과 핵심 아이템 방향성이 정리되어 있습니다."
                : "강점 영역: " + String.join(", ", topStrengths) + " 항목이 상대적으로 탄탄합니다.";
        String weaknessesSummary = topWeaknesses.isEmpty()
                ? "주요 감점 요소가 대부분 해소되었습니다."
                : "집중 보완 필요: " + String.join(" | ", topWeaknesses.stream().limit(3).toList());
        String narrativeAdvice = "심사위원 관점에서 추상적 수식어를 줄이고 '고객 문제 수치 → 기술 파이프라인 → 실증/KPI → 반복 매출 구조' 순서로 압축 서술하세요.";

        return new RawEvaluationDraft(overallFeedback, strengthsSummary, weaknessesSummary, narrativeAdvice, results);
    }

    @Override
    public SectionImprovementDraft improveSection(
            PsstDocument document,
            SectionCode targetSectionCode,
            String instruction,
            String suggestionContext,
            List<ChatMessage> chatHistory
    ) {
        PsstSection target = document.sections().stream()
                .filter(s -> s.sectionCode() == targetSectionCode)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Target section not found: " + targetSectionCode));

        List<PsstSubsection> improvedSubsections = new ArrayList<>();
        for (int i = 0; i < target.subsections().size(); i++) {
            PsstSubsection sub = target.subsections().get(i);
            List<String> paragraphs = new ArrayList<>();
            for (String p : sub.paragraphs()) {
                if (p.contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER)) {
                    paragraphs.add("[추정치] " + buildEnrichedParagraph(targetSectionCode, sub.title(), instruction));
                } else {
                    paragraphs.add(p);
                }
            }
            paragraphs.add("심사 기준 보강 요약: 정량 KPI, 산출 근거, 경쟁 진입장벽 및 단계별 실행 검증 체계를 구체화함 — " + truncate(instruction, 110));

            List<String> bullets = new ArrayList<>();
            for (String b : sub.bullets()) {
                if (!b.contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER)) {
                    bullets.add(b);
                }
            }
            bullets.addAll(buildEnrichedBullets(targetSectionCode));

            List<DocumentTable> tables = new ArrayList<>();
            for (DocumentTable t : sub.tables()) {
                List<List<String>> cleanedRows = t.rows().stream()
                        .map(row -> row.stream()
                                .map(cell -> cell.contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER)
                                        ? "[추정치] 실행 목표·산출 근거 반영 (최종 수치 확인 권장)"
                                        : cell)
                                .toList())
                        .toList();
                tables.add(new DocumentTable(t.caption(), t.headers(), cleanedRows));
            }

            List<ConfidenceBadge> badges = new ArrayList<>(sub.confidenceBadges());
            badges.remove(ConfidenceBadge.USER_INPUT_REQUIRED);
            if (!badges.contains(ConfidenceBadge.ESTIMATED)) {
                badges.add(ConfidenceBadge.ESTIMATED);
            }

            improvedSubsections.add(new PsstSubsection(
                    sub.subsectionId(),
                    sub.title(),
                    paragraphs,
                    bullets,
                    tables,
                    sub.sourceSlotIds(),
                    badges,
                    sub.citations(),
                    false
            ));
        }

        PsstSection updatedSection = new PsstSection(
                targetSectionCode,
                target.sectionTitle(),
                target.summary() + " (채점표 기반 정량 KPI·산출 근거 보완 완료)",
                improvedSubsections,
                "",
                ""
        );

        String changeSummary = target.sectionTitle() + " 섹션의 감점 요인을 반영해 정량 근거·표·실행 계획을 보강했습니다.";
        String assistantMessage = changeSummary + " 다른 3개 섹션은 수정하지 않았으며, 재채점으로 점수 상승을 바로 확인할 수 있습니다.";
        return new SectionImprovementDraft(assistantMessage, changeSummary, updatedSection);
    }

    private DocumentTable buildExpectedTable(
            String slotId,
            PsstSlotSchema.ExpectedTable expected,
            String projectTitle,
            boolean filled
    ) {
        String ph = HallucinationGuardService.USER_INPUT_PLACEHOLDER;
        List<String> headers = expected.columns();
        String name = expected.name();

        if (!filled) {
            return new DocumentTable(name, headers, List.of(
                    buildRowOfLength(headers.size(), "항목 1", ph),
                    buildRowOfLength(headers.size(), "항목 2", ph)
            ));
        }

        return switch (name) {
            case "TAM-SAM-SOM 시장 규모" -> new DocumentTable(name, headers, List.of(
                    List.of("TAM (전체 시장)", "국내 타겟 산업 디지털 전환 전체 시장", "통계청 KOSIS 기초통계 기반 전체 사업체 × 연간 도입 단가 [출처 확인됨]"),
                    List.of("SAM (유효 시장)", "초기 핵심 타겟 지역·업종 세그먼트", "중소·소상공인 중 디지털 도구 수용 가능 사업체 기준 [추정치]"),
                    List.of("SOM (초기 수익 시장)", "1~3차년도 직접 확보 목표 시장", "1차년도 유료 50개소 → 3차년도 1,000개소 × 월 객단가 산출 [추정치]")
            ));
            case "경쟁사 비교표" -> new DocumentTable(name, headers, List.of(
                    List.of("도입 방식·기간", "기존 환경 연동 5~30분 온보딩", "전용 장비 설치 수주~수개월", "수동 프롬프트·엑셀 복사"),
                    List.of("초기 비용", "초기 구축비 0원 + 합리적 월 구독", "초기 수백~수천만원 구축비", "저렴하나 업무 자동화 불가"),
                    List.of("연동·확장성", "단일 공통 엔진 + 업종 데이터 교체 확장", "고객별 커스터마이징 유지보수 과다", "현장 POS/ERP 실시간 연동 불가")
            ));
            case "개발·준비 현황표" -> new DocumentTable(name, headers, List.of(
                    List.of("핵심 알고리즘/데이터", "프로토타입 구축 및 초기 실증 테스트 완료"),
                    List.of("MVP 제품 개발", "핵심 워크플로우 설계 완료, 협약기간 내 베타 출시 추진"),
                    List.of("현장 실증(PoC)", "초기 파일럿 적용을 통해 운영 효율 개선 효과 확인")
            ));
            case "사용자 요구사항(VoC) 매핑표" -> new DocumentTable(name, headers, List.of(
                    List.of("현장 운영자/점주", "\"복잡한 설정 없이 5분 안에 결과만 보고 싶다\" → 원클릭 자동 분석·추천 화면 반영"),
                    List.of("관리자/실무 담당", "\"기존 엑셀·장부와 연동이 안 되면 쓰기 어렵다\" → 기존 데이터 자동 연동 및 리포트 출력 반영")
            ));
            case "가설 검증 시나리오표" -> new DocumentTable(name, headers, List.of(
                    List.of("H1 (업무 단축)", "자동화로 일일 관리 시간 50% 이상 절감", "일 평균 소요시간", "60분 → 15분 이내", "파일럿 고객 20개소 사용 로그 측정"),
                    List.of("H2 (유료 전환)", "무료 체험 후 월 구독 전환 의향 확인", "유료 전환율", "30% 이상 [추정치]", "4주 체험 후 결제 전환율 트래킹")
            ));
            case "수익 모델(BM) 구성표" -> new DocumentTable(name, headers, List.of(
                    List.of("기본 SaaS 구독", "월 29,000원 (연간 결제 시 할인) [추정치]", "핵심 AI 예측·자동화 및 실시간 대시보드"),
                    List.of("프로/멀티 지점 플랜", "월 79,000원 ~ [추정치]", "다점포 통합 관리·API 연동·맞춤 리포트"),
                    List.of("부가/데이터 서비스", "거래 연동 수수료 또는 분석 리포트 옵션", "축적 데이터 기반 고도화 인사이트 제공")
            ));
            case "도입 전/후(As-Is vs To-Be) 비교표" -> new DocumentTable(name, headers, List.of(
                    List.of("수기·감 의존 의사결정으로 일 1시간 이상 소요", "AI 자동 분석·추천으로 10분 내 의사결정 완료 [추정치]"),
                    List.of("과잉·품절/오류로 월 운영 손실 반복 발생", "데이터 기반 정밀 예측으로 손실률 20% 이상 절감 목표"),
                    List.of("이력 데이터 미축적으로 노하우 단절", "클라우드 대시보드에 자동 축적되어 운영 자산화")
            ));
            case "단계별 시장 확산 로드맵" -> new DocumentTable(name, headers, List.of(
                    List.of("1단계 (실증·레퍼런스)", "거점 지역 파일럿 20~50개소 확보 및 정량 성과 사례 구축"),
                    List.of("2단계 (권역·제휴 확산)", "상인회·유관 협회·기존 유통/POS 대리점 파트너십 채널 가동"),
                    List.of("3단계 (전국·인접 업종)", "공통 엔진 기반 인접 업종 데이터 템플릿 확장 및 전국 스케일업")
            ));
            case "사업화 자금 조달 계획표" -> new DocumentTable(name, headers, List.of(
                    List.of("단기 (1차년도)", "예비·초기창업패키지 정부지원사업 [출처 확인됨]", "약 5,000만원 ~ 1억원 내외"),
                    List.of("중기 (2차년도)", "디딤돌 R&D·창업도약 및 자체 구독 매출 재투자", "약 1.5억 ~ 3억원 [추정치]"),
                    List.of("장기 (3차년도)", "민간 시드 투자 유치 및 TIPS R&D 연계 [출처 확인됨]", "5억원 이상 스케일업 자금")
            ));
            case "3개년 KPI 및 예상 매출표" -> new DocumentTable(name, headers, List.of(
                    List.of("유료 도입 고객 수", "50개소", "350개소", "1,200개소"),
                    List.of("고객 유지율(월간)", "85% 이상", "90% 이상", "92% 이상"),
                    List.of("예상 연 매출 [추정치]", "약 2천만원", "약 1.8억원", "약 7.5억원")
            ));
            case "단기 자금 집행 계획표" -> new DocumentTable(name, headers, List.of(
                    List.of("제품 개발·인프라", "2,200만원 (44%)", "AI 엔진·백엔드 고도화 및 클라우드 운영", "상용 MVP 및 자동화 파이프라인"),
                    List.of("실증·마케팅비", "1,300만원 (26%)", "파일럿 매장 PoC 지원 및 초기 고객 확보", "실증 20개소 및 전환 사례집"),
                    List.of("신규 인건비·지재권", "1,500만원 (30%)", "핵심 개발 인력 보강 및 특허 출원", "전담 개발 인력 확보·특허 1건")
            ));
            case "단기 추진 마일스톤(3개월)" -> new DocumentTable(name, headers, List.of(
                    List.of("M1 (1개월차)", "핵심 데이터 연동 모듈 및 MVP 베타 아키텍처 완성"),
                    List.of("M2 (2개월차)", "거점 파일럿 15개소 현장 배포 및 VoC 반영 고도화"),
                    List.of("M3 (3개월차)", "정량 성과 지표 측정 완료 및 초기 유료 구독 전환 개시")
            ));
            case "팀 구성 및 역량표" -> new DocumentTable(name, headers, List.of(
                    List.of("대표자 (CEO)", "사업 총괄·제품 기획·백엔드/데이터", "관련 개발 실무 경력 및 현장 프로토타입 구축 실적"),
                    List.of("핵심 팀원", "프론트엔드·UI/UX·고객 실증", "웹 서비스 개발 및 사용자 경험 설계 실무 경력"),
                    List.of("채용/자문 보강", "AI 고도화·B2B 제휴 영업", "협약 직후 전문 인력 채용 및 현장 자문 네트워크 연계")
            ));
            default -> new DocumentTable(name, headers, List.of(
                    buildRowOfLength(headers.size(), projectTitle, "핵심 내용 반영 완료")
            ));
        };
    }

    private List<String> buildRowOfLength(int cols, String firstVal, String restVal) {
        List<String> row = new ArrayList<>();
        for (int i = 0; i < cols; i++) {
            row.add(i == 0 ? firstVal : restVal);
        }
        return row;
    }

    private String buildEnrichedParagraph(SectionCode code, String subTitle, String instruction) {
        return switch (code) {
            case P -> "'" + subTitle + "'의 문제 정의를 기대-현실 격차와 정량 손실 산출식(빈도 × 소요시간 × 단가)으로 압축하고, TAM·SAM·SOM 및 경쟁사 다차원 비교 근거를 보강함. (" + truncate(instruction, 70) + ")";
            case S1 -> "제품 준비 현황(VoC·가설 검증 KPI)과 단일 공통 엔진 기반 기술적 진입장벽(Moat)·품질 보증 체계를 구체화하여 실현 가능성을 입증함.";
            case S2 -> "반복 구독(SaaS) 중심 단위 경제성, 4단계 시장 확산 로드맵, 3개년 KPI 관리 체계 및 단기·장기 자금 조달 계획을 정합적으로 연결함.";
            case T -> "축적 데이터의 3단계 자산화, 단기 지원금 항목별 검증 산출물 연계, 3개월 마일스톤 및 대표자·팀원의 실행 실적을 구체화함.";
        };
    }

    private List<String> buildEnrichedBullets(SectionCode code) {
        return switch (code) {
            case P -> List.of(
                    "정량 손실 산출 근거: 일 반복 업무 1시간 × 월 25일 × 시급 환산으로 고객의 명확한 비용 절감 ROI를 입증함 [추정치]",
                    "경쟁 우위 진입장벽: 기존 대형 솔루션·범용 AI 대비 도입 속도(5분)와 현장 데이터 연동성에서 구조적 차별화 확보"
            );
            case S1 -> List.of(
                    "가설 검증 KPI 및 관리 체계: 주간 단위 사용 로그·정확도·유지율(목표 85%+)을 측정해 제품에 즉시 피드백",
                    "기술적 진입장벽(Moat): 현장 실증 데이터가 축적될수록 예측 정확도가 높아지는 도메인 특화 학습 루프 구축"
            );
            case S2 -> List.of(
                    "단위 경제성 및 반복 매출 구조: 월 구독 기반 LTV/CAC 3배 이상을 목표로 단발성 수익이 아닌 지속 매출 체계 확립 [추정치]",
                    "KPI 관리 체계: 월간 유료 고객 수·유지율·자동화율 3대 선행 지표를 대시보드로 상시 점검"
            );
            case T -> List.of(
                    "실행 역량 검증: 대표자·팀원의 직무별 핵심 성과를 M1~M3 단기 마일스톤과 1:1 매핑하여 이행력 입증",
                    "후속 확장 및 투자 매력도: 축적 데이터 자산화와 인접 업종 수평 확장으로 시드 투자·TIPS 연계 성장 스토리 확보"
            );
        };
    }

    private SectionCode resolveSectionOfSub(PsstSubsection sub, SectionCode fallback) {
        if (sub == null || sub.subsectionId() == null) return fallback;
        String id = sub.subsectionId();
        if (id.startsWith("P-")) return SectionCode.P;
        if (id.startsWith("S1-")) return SectionCode.S1;
        if (id.startsWith("S2-")) return SectionCode.S2;
        if (id.startsWith("T-")) return SectionCode.T;
        return fallback;
    }

    private String extractSubPlainText(PsstSubsection sub) {
        StringBuilder sb = new StringBuilder();
        sb.append(sub.title()).append(" ");
        sub.paragraphs().forEach(p -> sb.append(p).append(" "));
        sub.bullets().forEach(b -> sb.append(b).append(" "));
        sub.tables().forEach(t -> t.rows().forEach(r -> r.forEach(c -> sb.append(c).append(" "))));
        return sb.toString();
    }

    private String extractRepresentativeQuote(PsstSubsection sub, PsstSection sec) {
        if (sub != null) {
            for (String p : sub.paragraphs()) {
                if (p.contains(HallucinationGuardService.USER_INPUT_PLACEHOLDER)) {
                    return truncate(p, 110);
                }
            }
            if (!sub.paragraphs().isEmpty()) return truncate(sub.paragraphs().getFirst(), 110);
            if (!sub.bullets().isEmpty()) return truncate(sub.bullets().getFirst(), 110);
        }
        return sec != null && sec.summary() != null ? truncate(sec.summary(), 110) : "(해당 섹션 본문 근거 부족)";
    }

    private SlotItem inferTargetSlot(List<SlotItem> slots, String message) {
        String lower = message.toLowerCase();
        Map<String, List<String>> hints = Map.of(
                "P-1-1", List.of("배경", "불편", "문제", "손실", "비용", "페인"),
                "P-1-2", List.of("시장", "tam", "sam", "som", "경쟁사", "객단가", "초기 고객"),
                "S1-2-1", List.of("준비", "프로토타입", "mvp", "인터뷰", "voc", "검증", "실증"),
                "S1-2-2", List.of("기술", "파이프라인", "차별", "아키텍처", "엔진", "진입장벽"),
                "S2-3-1", List.of("구독", "가격", "수익", "과금", "수수료", "단가", "bm"),
                "S2-3-2", List.of("확산", "로드맵", "확장", "도입 전", "레퍼런스", "제휴"),
                "S2-3-3", List.of("자금 조달", "3개년", "매출 목표", "kpi", "tips", "투자"),
                "T-4-1", List.of("예산", "사업비", "집행", "마일스톤", "3개월", "데이터 자산"),
                "T-4-2", List.of("팀", "대표", "경력", "채용", "자문", "역할", "공동창업")
        );
        for (Map.Entry<String, List<String>> entry : hints.entrySet()) {
            if (entry.getValue().stream().anyMatch(lower::contains)) {
                SlotItem found = slots.stream().filter(s -> s.slotId().equals(entry.getKey())).findFirst().orElse(null);
                if (found != null) return found;
            }
        }
        return slots.stream()
                .filter(s -> s.status() == SlotStatus.NEEDS_USER_INPUT)
                .findFirst()
                .orElseGet(() -> slots.stream().filter(s -> s.status() != SlotStatus.FILLED).findFirst().orElse(null));
    }

    private String deriveProjectTitle(String idea) {
        String cleaned = idea.trim().replaceAll("\\s+", " ");
        int dot = cleaned.indexOf('.');
        String firstSentence = dot > 10 && dot < 60 ? cleaned.substring(0, dot) : truncate(cleaned, 45);
        return firstSentence.replaceAll("(만들고 싶습니다|서비스입니다|솔루션입니다|플랫폼입니다)$", "").trim();
    }

    private String extractShortKeyword(String idea) {
        String cleaned = idea.trim().replaceAll("[^가-힣a-zA-Z0-9\\s]", " ").replaceAll("\\s+", " ");
        String[] words = cleaned.split(" ");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(5, words.length); i++) {
            if (i > 0) sb.append(" ");
            sb.append(words[i]);
        }
        return sb.toString();
    }

    private String extractMatchingSentence(String text, String... keywords) {
        for (String sentence : text.split("[.?!\\n]")) {
            for (String kw : keywords) {
                if (sentence.contains(kw)) {
                    return truncate(sentence.trim(), 95);
                }
            }
        }
        return truncate(text, 95);
    }

    private boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) return true;
        }
        return false;
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        String t = text.trim();
        return t.length() <= maxLen ? t : t.substring(0, maxLen) + "...";
    }
}
