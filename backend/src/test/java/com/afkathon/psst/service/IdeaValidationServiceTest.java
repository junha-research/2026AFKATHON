package com.afkathon.psst.service;

import com.afkathon.psst.exception.InvalidIdeaException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdeaValidationServiceTest {

    private final IdeaValidationService validationService = new IdeaValidationService();

    @Test
    @DisplayName("FR-001 예외 경로: null 입력 시 InvalidIdeaException 및 한국어 입력 가이드를 반환한다")
    void rejectsNullIdea() {
        assertThatThrownBy(() -> validationService.validateAndNormalize(null))
                .isInstanceOf(InvalidIdeaException.class)
                .satisfies(ex -> {
                    InvalidIdeaException invalid = (InvalidIdeaException) ex;
                    assertThat(invalid.getCode()).isEqualTo("INVALID_IDEA_INPUT");
                    assertThat(invalid.getMessage()).contains("사업 아이디어");
                    assertThat(invalid.getHints()).isNotEmpty();
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   \n\t  ",
            "카페 앱",
            "ㅋㅋㅋㅋㅋㅋㅎㅎㅎㅎㅎㅎ",
            "가가가가가가가가가가가가가가가가"
    })
    @DisplayName("FR-001 예외 경로: 공백, 너무 짧은 입력, 자음·모음 반복, 동일 문자 반복 입력을 차단한다")
    void rejectsInvalidIdeas(String rawInput) {
        assertThatThrownBy(() -> validationService.validateAndNormalize(rawInput))
                .isInstanceOf(InvalidIdeaException.class)
                .satisfies(ex -> {
                    InvalidIdeaException invalid = (InvalidIdeaException) ex;
                    assertThat(invalid.getCode()).isEqualTo("INVALID_IDEA_INPUT");
                    assertThat(invalid.getHints()).containsAll(IdeaValidationService.INPUT_GUIDE_EXAMPLES);
                });
    }

    @Test
    @DisplayName("유효한 한국어 창업 아이디어는 공백을 정규화해 통과시킨다")
    void acceptsAndNormalizesValidKoreanIdea() {
        String raw = "  동네   카페 점주들의 식자재 폐기를 줄이기 위해\nPOS 매출과 날씨를 연동해 적정 발주량을 추천하는 AI SaaS  ";
        String normalized = validationService.validateAndNormalize(raw);

        assertThat(normalized)
                .isEqualTo("동네 카페 점주들의 식자재 폐기를 줄이기 위해 POS 매출과 날씨를 연동해 적정 발주량을 추천하는 AI SaaS");
    }

    @Test
    @DisplayName("UI 기준(최소 10자)과 동일하게 10자 이상 의미 있는 입력은 통과하고 9자는 차단한다")
    void enforcesTenCharMeaningfulMinimum() {
        assertThat(validationService.validateAndNormalize("동네 카페 AI 발주 SaaS"))
                .isEqualTo("동네 카페 AI 발주 SaaS");

        assertThatThrownBy(() -> validationService.validateAndNormalize("동네카페발주도우미"))
                .isInstanceOf(InvalidIdeaException.class)
                .satisfies(ex -> assertThat(((InvalidIdeaException) ex).getCode()).isEqualTo("INVALID_IDEA_INPUT"));
    }

    @Test
    @DisplayName("결함 G 방지: 4,500자 초과 아이디어 입력은 400(INVALID_IDEA_INPUT)으로 거부되고 4,500자 이하는 통과한다")
    void rejectsIdeaExceedingMaxLength() {
        String maxValid = "가나다라마바사아자차".repeat(450); // 4,500 chars
        assertThat(validationService.validateAndNormalize(maxValid)).hasSize(4500);

        String tooLong = maxValid + "카"; // 4,501 chars
        assertThatThrownBy(() -> validationService.validateAndNormalize(tooLong))
                .isInstanceOf(InvalidIdeaException.class)
                .satisfies(ex -> assertThat(((InvalidIdeaException) ex).getCode()).isEqualTo("INVALID_IDEA_INPUT"));
    }
}
