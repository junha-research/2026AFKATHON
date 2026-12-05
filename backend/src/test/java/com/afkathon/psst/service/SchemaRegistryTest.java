package com.afkathon.psst.service;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.schema.RubricSchema;
import com.afkathon.psst.schema.SampleIdeasSchema;
import com.afkathon.psst.schema.SchemaRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SchemaRegistryTest {

    private SchemaRegistry schemaRegistry;

    @BeforeEach
    void setUp() {
        schemaRegistry = new SchemaRegistry(new ObjectMapper(), new AppProperties());
        schemaRegistry.loadSchemas();
    }

    @Test
    @DisplayName("승인된 psst-slots.json 스키마(4대 영역, 9개 슬롯 P-1-1~T-4-2)가 정상 로드된다")
    void loadsApprovedPsstSlotSchema() {
        PsstSlotSchema slotSchema = schemaRegistry.getSlotSchema();
        assertThat(slotSchema).isNotNull();
        assertThat(slotSchema.schemaVersion()).isNotBlank();
        assertThat(slotSchema.sections())
                .hasSize(4)
                .extracting(PsstSlotSchema.SectionDefinition::id)
                .containsExactly(SectionCode.P, SectionCode.S1, SectionCode.S2, SectionCode.T);

        List<PsstSlotSchema.SlotDefinition> allSlots = schemaRegistry.getAllSlots();
        assertThat(allSlots)
                .hasSize(9)
                .extracting(PsstSlotSchema.SlotDefinition::id)
                .containsExactly(
                        "P-1-1", "P-1-2",
                        "S1-2-1", "S1-2-2",
                        "S2-3-1", "S2-3-2", "S2-3-3",
                        "T-4-1", "T-4-2"
                );
    }

    @Test
    @DisplayName("승인된 evaluation-rubric.json 스키마(4개 카테고리, 8개 항목 E-01~E-08, 총점 100점)가 정상 로드된다")
    void loadsApprovedRubricSchema() {
        RubricSchema rubric = schemaRegistry.getRubricSchema();
        assertThat(rubric).isNotNull();
        assertThat(rubric.schemaVersion()).isNotBlank();
        assertThat(rubric.maxTotalScore()).isEqualTo(100);
        assertThat(rubric.categories()).hasSize(4);

        List<RubricSchema.CriterionView> criteria = schemaRegistry.getAllCriteria();
        assertThat(criteria)
                .hasSize(8)
                .extracting(RubricSchema.CriterionView::criterionId)
                .containsExactly("E-01", "E-02", "E-03", "E-04", "E-05", "E-06", "E-07", "E-08");

        int totalMaxScore = criteria.stream().mapToInt(RubricSchema.CriterionView::maxScore).sum();
        assertThat(totalMaxScore).isEqualTo(100);

        assertThat(rubric.eligibilityTiers()).isNotEmpty();
        assertThat(schemaRegistry.resolveTier(90).label()).isNotBlank();
        assertThat(schemaRegistry.resolveTier(55).label()).isNotBlank();
    }

    @Test
    @DisplayName("sample-ideas.json 및 대표 추천 예시 아이디어(featured=true)가 정상 로드된다")
    void loadsSampleIdeasWithFeaturedSample() {
        SampleIdeasSchema samples = schemaRegistry.getSampleIdeasSchema();
        assertThat(samples).isNotNull();
        assertThat(samples.samples()).isNotEmpty();

        SampleIdeasSchema.SampleIdea featured = schemaRegistry.getFeaturedSample();
        assertThat(featured).isNotNull();
        assertThat(featured.featured()).isTrue();
        assertThat(featured.ideaPrompt()).isNotBlank();
        assertThat(featured.title()).isNotBlank();
    }
}
