package com.afkathon.psst.service;

import com.afkathon.psst.dto.SlotResearchResponse;
import com.afkathon.psst.model.ConfidenceBadge;
import com.afkathon.psst.model.ResearchStatus;
import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SlotStatus;
import com.afkathon.psst.model.SourceCitation;
import com.afkathon.psst.schema.PsstSlotSchema;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * FR-003, NFR-002, G-003:
 * 웹 조사 근거가 없거나 검색에 실패한 수치·통계의 임의 생성을 차단하고,
 * 모든 결과에 신뢰도 배지([출처 확인됨]/[추정치]/[사용자 입력 필요])를 강제한다.
 */
@Service
public class HallucinationGuardService {

    public static final String USER_INPUT_PLACEHOLDER = "[사용자 입력 필요]";
    private static final Pattern NUMERIC_CLAIM_PATTERN = Pattern.compile("\\d+(?:[.,]\\d+)?\\s*(?:조|억|만|천|%|원|달러|명|개소|건|배|배수)");

    public SlotResearchResponse enforceResearchGuardrails(
            PsstSlotSchema.SlotDefinition slotDef,
            SlotItem existingSlot,
            String queryUsed,
            String rawSummary,
            List<SlotResearchResponse.ResearchFinding> rawFindings,
            List<SourceCitation> rawCitations,
            boolean searchSucceeded,
            long elapsedMs
    ) {
        List<SourceCitation> validCitations = sanitizeAndDeduplicateCitations(rawCitations);

        if (!searchSucceeded) {
            return buildFallbackResponse(
                    slotDef,
                    existingSlot,
                    queryUsed,
                    ResearchStatus.FAILED_RETRYABLE,
                    "실시간 웹 조사 중 일시적인 지연 또는 오류가 발생했습니다. 근거 없는 수치는 생성하지 않았습니다. 다시 시도하거나 직접 입력해 주세요.",
                    elapsedMs
            );
        }

        if (validCitations.isEmpty()) {
            return buildFallbackResponse(
                    slotDef,
                    existingSlot,
                    queryUsed,
                    ResearchStatus.NO_RELIABLE_SOURCE,
                    "실시간 웹 검색 엔진이 연결되지 않았거나 검증된 출처를 찾지 못했습니다. [사용자 입력 필요]로 전환합니다.",
                    elapsedMs
            );
        }

        // 유효 출처가 있는 경우 각 finding의 출처 연결 및 배지 검증
        Map<String, SourceCitation> citationByUrl = new LinkedHashMap<>();
        for (SourceCitation c : validCitations) {
            citationByUrl.put(c.url(), c);
        }

        List<SlotResearchResponse.ResearchFinding> guardedFindings = new ArrayList<>();
        if (rawFindings != null) {
            for (SlotResearchResponse.ResearchFinding f : rawFindings) {
                if (f == null || f.statement() == null || f.statement().isBlank()) {
                    continue;
                }
                String url = sanitizeHttpUrl(f.sourceUrl());
                boolean hasValidSource = url != null && citationByUrl.containsKey(url);
                ConfidenceBadge badge;
                String title = f.sourceTitle();

                if (hasValidSource) {
                    badge = (f.badge() == ConfidenceBadge.ESTIMATED)
                            ? ConfidenceBadge.ESTIMATED
                            : ConfidenceBadge.VERIFIED_SOURCE;
                    if (title == null || title.isBlank()) {
                        title = citationByUrl.get(url).title();
                    }
                } else {
                    // 출처 URL이 매핑되지 않은 경우: 대표 검증 출처와 연결 불가능하면 반드시 [추정치] 또는 [사용자 입력 필요]로 격하
                    if (NUMERIC_CLAIM_PATTERN.matcher(f.statement()).find()) {
                        SourceCitation fallbackSource = validCitations.getFirst();
                        url = fallbackSource.url();
                        title = fallbackSource.title();
                        badge = ConfidenceBadge.ESTIMATED;
                    } else {
                        badge = ConfidenceBadge.ESTIMATED;
                        url = null;
                    }
                }

                String statement = ensureBadgeInText(f.statement().trim(), badge);
                guardedFindings.add(new SlotResearchResponse.ResearchFinding(
                        statement,
                        badge,
                        badge.getLabel(),
                        url,
                        title
                ));
            }
        }

        if (guardedFindings.isEmpty()) {
            SourceCitation primary = validCitations.getFirst();
            String safeSummary = (rawSummary == null || rawSummary.isBlank())
                    ? primary.title() + " 참고 자료를 확인했습니다. 세부 수치는 원문 확인 후 반영해 주세요."
                    : rawSummary.trim();
            guardedFindings.add(new SlotResearchResponse.ResearchFinding(
                    ensureBadgeInText(safeSummary, ConfidenceBadge.VERIFIED_SOURCE),
                    ConfidenceBadge.VERIFIED_SOURCE,
                    ConfidenceBadge.VERIFIED_SOURCE.getLabel(),
                    primary.url(),
                    primary.title()
            ));
        }

        boolean hasVerified = guardedFindings.stream().anyMatch(f -> f.badge() == ConfidenceBadge.VERIFIED_SOURCE);
        ConfidenceBadge overallBadge = hasVerified ? ConfidenceBadge.VERIFIED_SOURCE : ConfidenceBadge.ESTIMATED;
        ResearchStatus researchStatus = hasVerified ? ResearchStatus.VERIFIED : ResearchStatus.PARTIAL_ESTIMATED;

        String summary = (rawSummary != null && !rawSummary.isBlank())
                ? rawSummary.trim()
                : guardedFindings.getFirst().statement();

        StringBuilder slotContentBuilder = new StringBuilder();
        slotContentBuilder.append(summary).append("\n");
        for (SlotResearchResponse.ResearchFinding f : guardedFindings) {
            slotContentBuilder.append("- ").append(f.statement());
            if (f.sourceUrl() != null) {
                slotContentBuilder.append(" (출처: ").append(f.sourceTitle() != null ? f.sourceTitle() : extractDomain(f.sourceUrl())).append(")");
            }
            slotContentBuilder.append("\n");
        }

        SlotItem updatedSlot = buildUpdatedSlot(
                slotDef,
                existingSlot,
                SlotStatus.FILLED,
                slotContentBuilder.toString().trim(),
                overallBadge,
                queryUsed,
                validCitations
        );

        return new SlotResearchResponse(
                slotDef.slotId(),
                researchStatus,
                overallBadge,
                overallBadge.getLabel(),
                true,
                queryUsed,
                summary,
                guardedFindings,
                validCitations,
                updatedSlot,
                hasVerified
                        ? "실시간 웹 조사 근거 " + validCitations.size() + "건을 확인해 슬롯에 반영했습니다."
                        : "일부 근거는 추정치로 표시되었습니다. 최종 제출 전 출처 링크를 확인해 주세요.",
                elapsedMs
        );
    }

    public SlotResearchResponse buildFallbackResponse(
            PsstSlotSchema.SlotDefinition slotDef,
            SlotItem existingSlot,
            String queryUsed,
            ResearchStatus status,
            String noticeMessage,
            long elapsedMs
    ) {
        String placeholderContent = USER_INPUT_PLACEHOLDER + " " + slotDef.title()
                + "에 대한 검증된 외부 통계를 찾지 못했습니다. 보유하신 객관적 수치·출처를 입력하거나 재조사를 시도해 주세요.";

        String preservedOrPlaceholder = (existingSlot != null && existingSlot.content() != null
                && !existingSlot.content().isBlank() && !existingSlot.content().contains(USER_INPUT_PLACEHOLDER))
                ? existingSlot.content() + "\n\n" + placeholderContent
                : placeholderContent;

        SlotItem updatedSlot = buildUpdatedSlot(
                slotDef,
                existingSlot,
                SlotStatus.NEEDS_USER_INPUT,
                preservedOrPlaceholder,
                ConfidenceBadge.USER_INPUT_REQUIRED,
                queryUsed,
                existingSlot != null ? existingSlot.citations() : List.of()
        );

        List<SlotResearchResponse.ResearchFinding> findings = List.of(
                new SlotResearchResponse.ResearchFinding(
                        USER_INPUT_PLACEHOLDER + " 객관적 통계·출처를 확보하지 못해 임의 수치를 생성하지 않았습니다.",
                        ConfidenceBadge.USER_INPUT_REQUIRED,
                        ConfidenceBadge.USER_INPUT_REQUIRED.getLabel(),
                        null,
                        null
                )
        );

        return new SlotResearchResponse(
                slotDef.slotId(),
                status,
                ConfidenceBadge.USER_INPUT_REQUIRED,
                ConfidenceBadge.USER_INPUT_REQUIRED.getLabel(),
                true,
                queryUsed,
                placeholderContent,
                findings,
                List.of(),
                updatedSlot,
                noticeMessage,
                elapsedMs
        );
    }

    public List<SourceCitation> sanitizeAndDeduplicateCitations(List<SourceCitation> rawCitations) {
        if (rawCitations == null || rawCitations.isEmpty()) {
            return List.of();
        }
        Map<String, SourceCitation> unique = new LinkedHashMap<>();
        int index = 1;
        for (SourceCitation c : rawCitations) {
            if (c == null) continue;
            String validUrl = sanitizeHttpUrl(c.url());
            if (validUrl == null) continue;
            if (!unique.containsKey(validUrl)) {
                String domain = (c.domain() != null && !c.domain().isBlank()) ? c.domain() : extractDomain(validUrl);
                String title = (c.title() != null && !c.title().isBlank()) ? c.title().trim() : domain;
                String citationId = (c.citationId() != null && !c.citationId().isBlank()) ? c.citationId() : "ref-" + index;
                ConfidenceBadge badge = (c.badge() != null && c.badge() != ConfidenceBadge.USER_INPUT_REQUIRED)
                        ? c.badge()
                        : ConfidenceBadge.VERIFIED_SOURCE;
                unique.put(validUrl, SourceCitation.of(citationId, title, validUrl, domain, c.snippet(), badge));
                index++;
            }
        }
        return List.copyOf(unique.values());
    }

    public String sanitizeHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String trimmed = rawUrl.trim();
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                return null;
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                return null;
            }
            return uri.toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public String extractDomain(String url) {
        try {
            String host = URI.create(url).getHost();
            if (host == null) return url;
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (Exception e) {
            return url;
        }
    }

    public String ensureBadgeInText(String text, ConfidenceBadge badge) {
        if (text == null || text.isBlank()) {
            return badge.getLabel();
        }
        if (text.contains(ConfidenceBadge.VERIFIED_SOURCE.getLabel())
                || text.contains(ConfidenceBadge.ESTIMATED.getLabel())
                || text.contains(ConfidenceBadge.USER_INPUT_REQUIRED.getLabel())) {
            return text;
        }
        return badge.getLabel() + " " + text;
    }

    private SlotItem buildUpdatedSlot(
            PsstSlotSchema.SlotDefinition slotDef,
            SlotItem existing,
            SlotStatus status,
            String content,
            ConfidenceBadge badge,
            String queryUsed,
            List<SourceCitation> citations
    ) {
        int order = existing != null ? existing.order() : 1;
        List<String> tableNames = slotDef.expectedTables().stream()
                .map(PsstSlotSchema.ExpectedTable::name)
                .toList();
        return new SlotItem(
                slotDef.slotId(),
                slotDef.sectionCode(),
                order,
                slotDef.title(),
                slotDef.description(),
                slotDef.required(),
                slotDef.researchable(),
                slotDef.writingPattern(),
                tableNames,
                status,
                status.getKoreanLabel(),
                content,
                badge,
                badge.getLabel(),
                existing != null && existing.followUpQuestion() != null ? existing.followUpQuestion() : slotDef.followUpQuestion(),
                slotDef.inputPlaceholder(),
                queryUsed,
                citations,
                Instant.now().toString()
        );
    }
}
