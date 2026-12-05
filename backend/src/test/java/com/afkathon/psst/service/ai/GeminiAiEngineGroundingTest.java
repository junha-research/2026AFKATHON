package com.afkathon.psst.service.ai;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.schema.PsstSlotSchema;
import com.afkathon.psst.service.HallucinationGuardService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GeminiAiEngineGroundingTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HallucinationGuardService guardService = new HallucinationGuardService();

    private PsstSlotSchema.SlotDefinition sampleSlot() {
        return new PsstSlotSchema.SlotDefinition(
                "P-1-2",
                SectionCode.P,
                "목표 시장 현황 및 문제의 중요성",
                true,
                true,
                List.of("시장 규모 통계"),
                List.of(),
                List.of(),
                "타겟 시장 규모를 조사할까요?"
        );
    }

    @Test
    @DisplayName("결함 A 방지: groundingChunks에 실제 포함된 URL만 VERIFIED_SOURCE로 통과하고 LLM이 지어낸 sourceUrl은 격하된다")
    void allowsOnlyGroundedChunkUrlsAsVerifiedSource() throws Exception {
        GeminiApiClient mockClient = mock(GeminiApiClient.class);
        JsonNode json = objectMapper.readTree("""
                {
                  "summary": "국내 외식업 시장 현황",
                  "findings": [
                    {
                      "statement": "국내 외식업 사업체는 80만 개소 수준입니다.",
                      "badge": "VERIFIED_SOURCE",
                      "sourceUrl": "https://kosis.kr/stat/real",
                      "sourceTitle": "통계청 KOSIS"
                    },
                    {
                      "statement": "LLM이 지어낸 99조원 시장 규모",
                      "badge": "VERIFIED_SOURCE",
                      "sourceUrl": "https://fabricated-by-llm.example.com/fake",
                      "sourceTitle": "가짜 출처"
                    }
                  ]
                }
                """);

        List<SourceCitation> groundedChunks = List.of(
                SourceCitation.of("ref-1", "통계청 KOSIS", "https://kosis.kr/stat/real", "kosis.kr", "공식 통계", ConfidenceBadge.VERIFIED_SOURCE)
        );
        when(mockClient.generateWithGoogleSearch(anyString(), anyString(), anyString(), anyDouble()))
                .thenReturn(new GeminiApiClient.GroundedResponse("", json, groundedChunks, List.of("국내 외식업 시장 규모")));

        GeminiAiEngine engine = new GeminiAiEngine(mockClient, new PromptTemplates(objectMapper), new AppProperties(), guardService);
        AiEngine.RawResearchResult result = engine.researchSlot("카페 AI 발주 SaaS", sampleSlot(), List.of(), "외식업 시장 규모");

        assertThat(result.searchSucceeded()).isTrue();
        assertThat(result.citations()).hasSize(1);
        assertThat(result.citations().getFirst().url()).isEqualTo("https://kosis.kr/stat/real");

        List<SlotResearchResponse.ResearchFinding> findings = result.findings();
        assertThat(findings).hasSize(2);
        assertThat(findings.get(0).badge()).isEqualTo(ConfidenceBadge.VERIFIED_SOURCE);
        assertThat(findings.get(0).sourceUrl()).isEqualTo("https://kosis.kr/stat/real");

        assertThat(findings.get(1).badge()).isEqualTo(ConfidenceBadge.ESTIMATED);
        assertThat(findings.get(1).sourceUrl()).isNull();
    }

    @Test
    @DisplayName("결함 A 방지: groundingChunks가 비어 있고 LLM이 임의 sourceUrl만 반환하면 VERIFIED_SOURCE 0건, searchSucceeded=false, citations=[]가 된다")
    void returnsSearchFailedAndEmptyCitationsWhenGroundingChunksEmpty() throws Exception {
        GeminiApiClient mockClient = mock(GeminiApiClient.class);
        JsonNode json = objectMapper.readTree("""
                {
                  "summary": "가짜 요약",
                  "findings": [
                    {
                      "statement": "임의 시장 규모 500조원",
                      "badge": "VERIFIED_SOURCE",
                      "sourceUrl": "https://hallucinated.example.com/report",
                      "sourceTitle": "지어낸 보고서"
                    }
                  ]
                }
                """);

        when(mockClient.generateWithGoogleSearch(anyString(), anyString(), anyString(), anyDouble()))
                .thenReturn(new GeminiApiClient.GroundedResponse("", json, List.of(), List.of()));

        GeminiAiEngine engine = new GeminiAiEngine(mockClient, new PromptTemplates(objectMapper), new AppProperties(), guardService);
        AiEngine.RawResearchResult result = engine.researchSlot("카페 AI 발주 SaaS", sampleSlot(), List.of(), "외식업 시장 규모");

        assertThat(result.searchSucceeded()).isFalse();
        assertThat(result.citations()).isEmpty();
        assertThat(result.findings())
                .noneMatch(f -> f.badge() == ConfidenceBadge.VERIFIED_SOURCE);
    }
}
