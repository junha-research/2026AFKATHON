package com.afkathon.psst.service;

import com.afkathon.psst.exception.InvalidIdeaException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.regex.Pattern;

/**
 * FR-001 및 PRD 예외 경로:
 * 빈 입력 / 너무 짧은 입력 / 의미 없는 반복 문자열을 차단하고 예시 프롬프트와 입력 가이드를 반환한다.
 */
@Service
public class IdeaValidationService {

    private static final int MIN_MEANINGFUL_LENGTH = 10;
    private static final int MAX_IDEA_LENGTH = 4500;
    private static final Pattern MEANINGFUL_CHAR = Pattern.compile("[가-힣a-zA-Z0-9]");
    private static final Pattern REPEATED_CHAR = Pattern.compile("^(.)\\1{4,}$");
    private static final Pattern ONLY_JAMO = Pattern.compile("^[ㄱ-ㅎㅏ-ㅣ\\s!?.,~]+$");

    public static final List<String> INPUT_GUIDE_EXAMPLES = List.of(
            "누구(타겟 고객)의 어떤 문제(불편·비용)를 어떤 제품/서비스로 해결하려는지 한두 문장 이상 적어 주세요.",
            "예시 1: 동네 카페 점주들의 식자재 폐기를 줄이기 위해 POS 매출과 날씨를 연동해 적정 발주량을 추천하는 AI SaaS",
            "예시 2: 독거 고령층의 복약 누락을 방지하기 위해 음성 안부 전화로 복약을 확인하고 보호자에게 알리는 케어 서비스",
            "아이디어가 막막하다면 상단의 '예시 아이디어로 체험하기' 버튼으로 바로 시작할 수 있습니다."
    );

    public String validateAndNormalize(String rawIdea) {
        if (rawIdea == null || rawIdea.isBlank()) {
            throw new InvalidIdeaException(
                    "사업 아이디어를 입력해 주세요. 누구의 어떤 문제를 해결하는지 한두 문장 이상 작성하면 PSST 슬롯을 자동으로 구성해 드립니다.",
                    INPUT_GUIDE_EXAMPLES
            );
        }

        String normalized = rawIdea.trim().replaceAll("\\s+", " ");

        if (normalized.length() > MAX_IDEA_LENGTH) {
            throw new InvalidIdeaException(
                    "아이디어는 최대 " + MAX_IDEA_LENGTH + "자까지 입력할 수 있습니다. 핵심 문제와 해결 방안 중심으로 요약해 주세요.",
                    INPUT_GUIDE_EXAMPLES
            );
        }

        if (ONLY_JAMO.matcher(normalized).matches()) {
            throw new InvalidIdeaException(
                    "의미 있는 사업 아이디어 문장으로 입력해 주세요. (자음·모음 반복 입력은 분석할 수 없습니다.)",
                    INPUT_GUIDE_EXAMPLES
            );
        }

        String compact = normalized.replaceAll("\\s+", "");
        if (REPEATED_CHAR.matcher(compact).matches()) {
            throw new InvalidIdeaException(
                    "반복된 문자열 대신 실제 사업 아이디어를 구체적으로 입력해 주세요.",
                    INPUT_GUIDE_EXAMPLES
            );
        }

        long meaningfulCount = MEANINGFUL_CHAR.matcher(normalized).results().count();
        if (meaningfulCount < MIN_MEANINGFUL_LENGTH) {
            throw new InvalidIdeaException(
                    "아이디어가 너무 짧습니다. 최소 " + MIN_MEANINGFUL_LENGTH + "자 이상으로 타겟 고객과 해결하려는 문제를 간단히 설명해 주세요.",
                    INPUT_GUIDE_EXAMPLES
            );
        }

        long uniqueMeaningfulChars = normalized.codePoints()
                .filter(cp -> Character.isLetterOrDigit(cp))
                .distinct()
                .count();
        if (uniqueMeaningfulChars < 5) {
            throw new InvalidIdeaException(
                    "사업 아이디어의 핵심 내용(타겟 고객, 문제, 해결 방식)이 드러나도록 조금 더 구체적으로 입력해 주세요.",
                    INPUT_GUIDE_EXAMPLES
            );
        }

        return normalized;
    }
}
