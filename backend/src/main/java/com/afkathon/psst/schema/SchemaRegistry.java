package com.afkathon.psst.schema;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.model.SectionCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class SchemaRegistry {

    private static final Logger log = LoggerFactory.getLogger(SchemaRegistry.class);

    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;

    private PsstSlotSchema slotSchema;
    private RubricSchema rubricSchema;
    private SampleIdeasSchema sampleIdeasSchema;
    private List<PsstSlotSchema.SlotDefinition> flattenedSlots;
    private Map<String, PsstSlotSchema.SlotDefinition> slotById;
    private Map<SectionCode, PsstSlotSchema.SectionDefinition> sectionByCode;
    private List<RubricSchema.CriterionView> allCriteria;
    private Map<String, RubricSchema.CriterionView> criterionById;

    public SchemaRegistry(ObjectMapper objectMapper, AppProperties appProperties) {
        this.objectMapper = objectMapper;
        this.appProperties = appProperties;
    }

    @PostConstruct
    public void loadSchemas() {
        AppProperties.Schemas cfg = appProperties.getSchemas();

        this.slotSchema = loadSchemaWithPriority(
                cfg.getSlotSchemaPath(),
                List.of("../schemas/psst-slots.json", "schemas/psst-slots.json"),
                "schemas/psst-slots.json",
                PsstSlotSchema.class
        );
        this.rubricSchema = loadSchemaWithPriority(
                cfg.getRubricSchemaPath(),
                List.of("../schemas/evaluation-rubric.json", "schemas/evaluation-rubric.json"),
                "schemas/evaluation-rubric.json",
                RubricSchema.class
        );
        this.sampleIdeasSchema = loadSchemaWithPriority(
                cfg.getSampleIdeasPath(),
                List.of("../schemas/sample-ideas.json", "schemas/sample-ideas.json"),
                "schemas/sample-ideas.json",
                SampleIdeasSchema.class
        );

        this.flattenedSlots = slotSchema.allSlots();
        this.allCriteria = rubricSchema.allCriteria();
        validateSchemas();

        this.slotById = flattenedSlots.stream()
                .collect(Collectors.toMap(PsstSlotSchema.SlotDefinition::id, Function.identity()));
        this.sectionByCode = slotSchema.sections().stream()
                .collect(Collectors.toMap(PsstSlotSchema.SectionDefinition::id, Function.identity()));
        this.criterionById = allCriteria.stream()
                .collect(Collectors.toMap(RubricSchema.CriterionView::criterionId, Function.identity()));

        log.info("Loaded approved schemas: slots={} (v{}), rubricCategories={}, criteria={} (maxScore={}, v{}), samples={}",
                flattenedSlots.size(), slotSchema.schemaVersion(),
                rubricSchema.categories().size(), allCriteria.size(), rubricSchema.maxTotalScore(), rubricSchema.schemaVersion(),
                sampleIdeasSchema.samples().size());
    }

    private <T> T loadSchemaWithPriority(
            String configuredPath,
            List<String> repoRelativeCandidates,
            String classpathFallback,
            Class<T> targetClass
    ) {
        Resource resource = null;

        if (configuredPath != null && !configuredPath.isBlank()) {
            Path p = Path.of(configuredPath.trim());
            if (!Files.exists(p)) {
                throw new IllegalStateException("Configured schema path does not exist: " + p.toAbsolutePath());
            }
            resource = new FileSystemResource(p);
        } else {
            for (String candidate : repoRelativeCandidates) {
                Path p = Path.of(candidate);
                if (Files.exists(p)) {
                    resource = new FileSystemResource(p);
                    break;
                }
            }
        }

        if (resource == null) {
            resource = new ClassPathResource(classpathFallback);
        }

        if (!resource.exists()) {
            throw new IllegalStateException("Schema resource not found: " + resource.getDescription());
        }

        try (InputStream in = resource.getInputStream()) {
            log.info("Loading {} from {}", targetClass.getSimpleName(), resource.getDescription());
            return objectMapper.readValue(in, targetClass);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load schema from " + resource.getDescription(), e);
        }
    }

    private void validateSchemas() {
        if (slotSchema.sections() == null || slotSchema.sections().size() != 4) {
            throw new IllegalStateException("psst-slots.json must define exactly 4 PSST sections (P, S1, S2, T)");
        }
        Set<String> seenSlotIds = new HashSet<>();
        for (PsstSlotSchema.SlotDefinition slot : flattenedSlots) {
            if (!seenSlotIds.add(slot.id())) {
                throw new IllegalStateException("Duplicate slot id in psst-slots.json: " + slot.id());
            }
        }

        int rubricSum = allCriteria.stream().mapToInt(RubricSchema.CriterionView::maxScore).sum();
        if (rubricSum != rubricSchema.maxTotalScore()) {
            throw new IllegalStateException(
                    "Rubric criteria sum (" + rubricSum + ") does not match total_score (" + rubricSchema.maxTotalScore() + ")"
            );
        }
        for (RubricSchema.CategoryDefinition cat : rubricSchema.categories()) {
            int catSum = cat.criteria().stream().mapToInt(RubricSchema.CriterionDefinition::maxScore).sum();
            if (catSum != cat.maxScore()) {
                throw new IllegalStateException("Category " + cat.id() + " criteria sum mismatch: " + catSum + " != " + cat.maxScore());
            }
        }
        for (RubricSchema.CriterionView c : allCriteria) {
            for (String mappedSlot : c.mappedSlots()) {
                if (!seenSlotIds.contains(mappedSlot)) {
                    throw new IllegalStateException("Rubric criterion " + c.criterionId() + " references unknown slot: " + mappedSlot);
                }
            }
        }

        if (sampleIdeasSchema.samples() == null || sampleIdeasSchema.samples().isEmpty()) {
            throw new IllegalStateException("At least one sample idea must be defined in sample-ideas.json");
        }
    }

    public PsstSlotSchema getSlotSchema() {
        return slotSchema;
    }

    public RubricSchema getRubricSchema() {
        return rubricSchema;
    }

    public SampleIdeasSchema getSampleIdeasSchema() {
        return sampleIdeasSchema;
    }

    public List<PsstSlotSchema.SlotDefinition> getAllSlots() {
        return flattenedSlots;
    }

    public List<RubricSchema.CriterionView> getAllCriteria() {
        return allCriteria;
    }

    public Optional<PsstSlotSchema.SlotDefinition> findSlot(String slotId) {
        return Optional.ofNullable(slotById.get(slotId));
    }

    public List<PsstSlotSchema.SlotDefinition> getSlotsBySection(SectionCode code) {
        return flattenedSlots.stream()
                .filter(s -> s.sectionCode() == code)
                .toList();
    }

    public PsstSlotSchema.SectionDefinition getSection(SectionCode code) {
        return sectionByCode.get(code);
    }

    public Optional<RubricSchema.CriterionView> findCriterion(String criterionId) {
        return Optional.ofNullable(criterionById.get(criterionId));
    }

    public SampleIdeasSchema.SampleIdea getFeaturedSample() {
        return sampleIdeasSchema.samples().stream()
                .filter(SampleIdeasSchema.SampleIdea::featured)
                .findFirst()
                .orElse(sampleIdeasSchema.samples().getFirst());
    }

    public RubricSchema.EligibilityTier resolveTier(int totalScore) {
        return rubricSchema.eligibilityTiers().stream()
                .filter(t -> totalScore >= t.minScore() && totalScore <= t.maxScore())
                .findFirst()
                .orElse(new RubricSchema.EligibilityTier(0, 100, "보완 필요"));
    }
}
