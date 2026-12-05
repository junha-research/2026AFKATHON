package com.afkathon.psst.service;

import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.ResearchStatus;
import com.afkathon.psst.model.SectionCode;
import com.afkathon.psst.model.SlotStatus;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.schema.PsstSlotSchema;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HallucinationGuardServiceTest {

    private final HallucinationGuardService guardService = new HallucinationGuardService();

    private PsstSlotSchema.SlotDefinition sampleMarketSlot() {
        return new PsstSlotSchema.SlotDefinition(
                "P-1-2",
                SectionCode.P,
                "목표 시장 현황 및 문제의 중요성",
                true,
                true,
                List.of("시장 규모(TAM-SAM-SOM) 및 성장률 통계 제시"),
                List.of(new PsstSlotSchema.ExpectedTable("목표 시장 규모", List.of("구분", "규모", "출처"))),
                List.of(),
                "타겟 시장 규모와 경쟁사 한계를 조사할까요?"
        );
    }

    @Test
    @DisplayName("FR-003/NFR-002: 웹 검색 실패(searchSucceeded=false) 시 임의 수치 생성 없이 FAILED_RETRYABLE과 [사용자 입력 필요]를 반환한다")
    void returnsFailedRetryableWithoutHallucinationWhenSearchFails() {
        SlotResearchResponse res = guardService.enforceResearchGuardrails(
                sampleMarketSlot(),
                null,
                "국내 카페 AI 발주 SaaS 시장 규모",
                "임의 요약 100조원",
                List.of(new SlotResearchResponse.ResearchFinding("국내 시장 999조원", ConfidenceBadge.VERIFIED_SOURCE, "[출처 확인됨]", "https://example.com", "예시")),
                List.of(SourceCitation.of("ref-1", "예시", "https://example.com", "example.com", null, ConfidenceBadge.VERIFIED_SOURCE)),
                false,
                120L
        );

        assertThat(res.researchStatus()).isEqualTo(ResearchStatus.FAILED_RETRYABLE);
        assertThat(res.badge()).isEqualTo(ConfidenceBadge.USER_INPUT_REQUIRED);
        assertThat(res.badgeLabel()).isEqualTo("[사용자 입력 필요]");
        assertThat(res.retryable()).isTrue();
        assertThat(res.citations()).isEmpty();
        assertThat(res.summary()).contains("[사용자 입력 필요]");
        assertThat(res.summary()).doesNotContain("999조원");
        assertThat(res.updatedSlot().status()).isEqualTo(SlotStatus.NEEDS_USER_INPUT);
        assertThat(res.updatedSlot().content()).contains("[사용자 입력 필요]");
    }

    @Test
    @DisplayName("NFR-002/G-003: 검색 성공이나 유효 HTTPS 출처가 없고 비정상 URL(javascript:)만 있으면 NO_RELIABLE_SOURCE와 [사용자 입력 필요]를 반환한다")
    void returnsNoReliableSourceWhenCitationsEmptyOrUnsafe() {
        List<SourceCitation> unsafeCitations = List.of(
                SourceCitation.of("ref-bad-1", "XSS", "javascript:alert(1)", "bad", null, ConfidenceBadge.VERIFIED_SOURCE),
                SourceCitation.of("ref-bad-2", "Blank", "   ", "bad", null, ConfidenceBadge.VERIFIED_SOURCE)
        );

        SlotResearchResponse res = guardService.enforceResearchGuardrails(
                sampleMarketSlot(),
                null,
                "독거 고령층 복약 시장 통계",
                "가짜 요약",
                List.of(new SlotResearchResponse.ResearchFinding("시장 규모 50조원", ConfidenceBadge.ESTIMATED, "[추정치]", "javascript:alert(1)", "XSS")),
                unsafeCitations,
                true,
                85L
        );

        assertThat(res.researchStatus()).isEqualTo(ResearchStatus.NO_RELIABLE_SOURCE);
        assertThat(res.badge()).isEqualTo(ConfidenceBadge.USER_INPUT_REQUIRED);
        assertThat(res.badgeLabel()).isEqualTo("[사용자 입력 필요]");
        assertThat(res.citations()).isEmpty();
        assertThat(res.updatedSlot().content()).contains("[사용자 입력 필요]");
        assertThat(res.updatedSlot().citations()).isEmpty();
    }

    @Test
    @DisplayName("FR-003: 유효한 HTTPS 출처가 있으면 URL 중복을 제거하고 VERIFIED 상태와 [출처 확인됨] 배지를 슬롯에 반영한다")
    void deduplicatesValidHttpsCitationsAndMarksSlotVerified() {
        List<SourceCitation> rawCitations = List.of(
                SourceCitation.of("ref-1", "통계청 자료", "https://kostat.go.kr/stat/2025", "kostat.go.kr", "연평균 성장", ConfidenceBadge.VERIFIED_SOURCE),
                SourceCitation.of("ref-dup", "통계청 중복", "https://kostat.go.kr/stat/2025", "kostat.go.kr", "중복", ConfidenceBadge.VERIFIED_SOURCE),
                SourceCitation.of("ref-2", "중기부 보도자료", "https://www.mss.go.kr/news/10", "mss.go.kr", "소상공인 디지털 전환", ConfidenceBadge.VERIFIED_SOURCE),
                SourceCitation.of("ref-bad", "비허용 스킴", "ftp://files.example.com/data", "files.example.com", null, ConfidenceBadge.VERIFIED_SOURCE)
        );

        List<SlotResearchResponse.ResearchFinding> findings = List.of(
                new SlotResearchResponse.ResearchFinding(
                        "국내 외식·카페 소상공인 수는 약 80만 개소 이상으로 추산됩니다.",
                        ConfidenceBadge.VERIFIED_SOURCE,
                        ConfidenceBadge.VERIFIED_SOURCE.getLabel(),
                        "https://kostat.go.kr/stat/2025",
                        "통계청 자료"
                )
        );

        SlotResearchResponse res = guardService.enforceResearchGuardrails(
                sampleMarketSlot(),
                null,
                "국내 소상공인 카페 수 통계",
                "국내 외식·카페 디지털 전환 시장 현황을 확인했습니다.",
                findings,
                rawCitations,
                true,
                240L
        );

        assertThat(res.researchStatus()).isEqualTo(ResearchStatus.VERIFIED);
        assertThat(res.badge()).isEqualTo(ConfidenceBadge.VERIFIED_SOURCE);
        assertThat(res.badgeLabel()).isEqualTo("[출처 확인됨]");
        assertThat(res.citations())
                .hasSize(2)
                .extracting(SourceCitation::url)
                .containsExactly("https://kostat.go.kr/stat/2025", "https://www.mss.go.kr/news/10");
        assertThat(res.updatedSlot().status()).isEqualTo(SlotStatus.FILLED);
        assertThat(res.updatedSlot().confidenceBadge()).isEqualTo(ConfidenceBadge.VERIFIED_SOURCE);
        assertThat(res.updatedSlot().citations()).hasSize(2);
    }
}
