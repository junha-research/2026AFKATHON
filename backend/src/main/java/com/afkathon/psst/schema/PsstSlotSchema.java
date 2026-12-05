package com.afkathon.psst.schema;

import com.afkathon.psst.model.SectionCode;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 승인된 schemas/psst-slots.json (Q-001 해소 완료) 매핑 스키마.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PsstSlotSchema(
        @JsonProperty("$schema_version") String schemaVersion,
        String title,
        String description,
        List<SectionDefinition> sections
) {
    public List<SlotDefinition> allSlots() {
        return sections == null ? List.of() : sections.stream()
                .flatMap(sec -> sec.slots().stream().map(s -> s.withSection(sec.id())))
                .toList();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SectionDefinition(
            SectionCode id,
            String code,
            String name,
            String subtitle,
            List<SlotDefinition> slots
    ) {
        public SectionDefinition {
            slots = slots == null ? List.of() : List.copyOf(slots);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ExpectedTable(
            String name,
            List<String> columns
    ) {
        public ExpectedTable {
            columns = columns == null ? List.of() : List.copyOf(columns);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SubField(
            String key,
            String label,
            @JsonProperty("source_type") String sourceType
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SlotDefinition(
            String id,
            SectionCode sectionCode,
            String title,
            boolean required,
            boolean researchable,
            @JsonProperty("writing_pattern") List<String> writingPattern,
            @JsonProperty("expected_tables") List<ExpectedTable> expectedTables,
            @JsonProperty("sub_fields") List<SubField> subFields,
            @JsonProperty("prompt_question") String promptQuestion
    ) {
        public SlotDefinition {
            writingPattern = writingPattern == null ? List.of() : List.copyOf(writingPattern);
            expectedTables = expectedTables == null ? List.of() : List.copyOf(expectedTables);
            subFields = subFields == null ? List.of() : List.copyOf(subFields);
        }

        public SlotDefinition withSection(SectionCode secCode) {
            return new SlotDefinition(
                    id, secCode, title, required, researchable,
                    writingPattern, expectedTables, subFields, promptQuestion
            );
        }

        public String slotId() {
            return id;
        }

        public String followUpQuestion() {
            return promptQuestion;
        }

        public String description() {
            return writingPattern.isEmpty() ? title : writingPattern.getFirst();
        }

        public String inputPlaceholder() {
            if (!subFields.isEmpty()) {
                return "예: " + subFields.stream().map(SubField::label).reduce((a, b) -> a + ", " + b).orElse(title) + " 중심으로 입력해 주세요.";
            }
            return title + "에 대한 구체적인 근거와 수치를 입력해 주세요.";
        }
    }
}
