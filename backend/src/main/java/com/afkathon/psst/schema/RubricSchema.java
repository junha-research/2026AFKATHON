package com.afkathon.psst.schema;

import com.afkathon.psst.model.SectionCode;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 승인된 schemas/evaluation-rubric.json (Q-002 해소 완료) 매핑 스키마.
 */
public record RubricSchema(
        @JsonProperty("$schema_version") String schemaVersion,
        String title,
        String description,
        @JsonProperty("total_score") int maxTotalScore,
        @JsonProperty("rating_scale_anchors") List<RatingScaleAnchor> ratingScaleAnchors,
        @JsonProperty("eligibility_tiers") List<EligibilityTier> eligibilityTiers,
        List<CategoryDefinition> categories,
        @JsonProperty("qualitative_feedback_template") QualitativeFeedbackTemplate qualitativeFeedbackTemplate
) {
    public RubricSchema {
        ratingScaleAnchors = ratingScaleAnchors == null ? List.of() : List.copyOf(ratingScaleAnchors);
        eligibilityTiers = eligibilityTiers == null ? List.of() : List.copyOf(eligibilityTiers);
        categories = categories == null ? List.of() : List.copyOf(categories);
    }

    public List<CriterionView> allCriteria() {
        return categories.stream()
                .flatMap(cat -> cat.criteria().stream().map(c -> new CriterionView(
                        c.id(),
                        cat.id(),
                        cat.name(),
                        c.name(),
                        c.maxScore(),
                        c.mappedSlots(),
                        cat.mappedPsstSections(),
                        c.checkpoints(),
                        c.commonDeductionPatterns()
                )))
                .toList();
    }

    public record RatingScaleAnchor(
            double ratio,
            String label,
            @JsonProperty("ten_point_anchor") int tenPointAnchor,
            @JsonProperty("fifteen_point_anchor") int fifteenPointAnchor,
            String description
    ) {}

    public record EligibilityTier(
            @JsonProperty("min_score") int minScore,
            @JsonProperty("max_score") int maxScore,
            String label
    ) {}

    public record CategoryDefinition(
            String id,
            String name,
            @JsonProperty("max_score") int maxScore,
            @JsonProperty("mapped_psst_sections") List<SectionCode> mappedPsstSections,
            List<CriterionDefinition> criteria
    ) {
        public CategoryDefinition {
            mappedPsstSections = mappedPsstSections == null ? List.of() : List.copyOf(mappedPsstSections);
            criteria = criteria == null ? List.of() : List.copyOf(criteria);
        }
    }

    public record CriterionDefinition(
            String id,
            String name,
            @JsonProperty("max_score") int maxScore,
            @JsonProperty("mapped_slots") List<String> mappedSlots,
            List<String> checkpoints,
            @JsonProperty("common_deduction_patterns") List<String> commonDeductionPatterns
    ) {
        public CriterionDefinition {
            mappedSlots = mappedSlots == null ? List.of() : List.copyOf(mappedSlots);
            checkpoints = checkpoints == null ? List.of() : List.copyOf(checkpoints);
            commonDeductionPatterns = commonDeductionPatterns == null ? List.of() : List.copyOf(commonDeductionPatterns);
        }
    }

    public record QualitativeFeedbackTemplate(
            String strengths,
            String weaknesses,
            @JsonProperty("narrative_advice") String narrativeAdvice
    ) {}

    public record CriterionView(
            String criterionId,
            String categoryId,
            String categoryName,
            String name,
            int maxScore,
            List<String> mappedSlots,
            List<SectionCode> mappedSections,
            List<String> checkpoints,
            List<String> commonDeductionPatterns
    ) {
        public SectionCode primarySectionCode() {
            if (mappedSlots != null && !mappedSlots.isEmpty()) {
                String first = mappedSlots.getFirst();
                if (first.startsWith("P-")) return SectionCode.P;
                if (first.startsWith("S1-")) return SectionCode.S1;
                if (first.startsWith("S2-")) return SectionCode.S2;
                if (first.startsWith("T-")) return SectionCode.T;
            }
            return mappedSections != null && !mappedSections.isEmpty() ? mappedSections.getFirst() : SectionCode.P;
        }
    }
}
