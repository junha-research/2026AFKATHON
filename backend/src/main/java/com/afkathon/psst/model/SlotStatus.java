package com.afkathon.psst.model;

/**
 * FR-002: 슬롯의 보완 상태 분류
 * - FILLED: 아이디어 또는 사용자/조사 결과로 충분히 채워짐
 * - NEEDS_USER_INPUT: 추가 질문 필요 (창업자 내부 정보/경험/가격/팀 정보 등)
 * - NEEDS_RESEARCH: AI 웹 조사 가능 (시장 규모, 경쟁사, 트렌드 등 객관적 근거 필요)
 */
public enum SlotStatus {
    FILLED("작성 완료"),
    NEEDS_USER_INPUT("추가 질문 필요"),
    NEEDS_RESEARCH("AI 웹 조사 가능");

    private final String koreanLabel;

    SlotStatus(String koreanLabel) {
        this.koreanLabel = koreanLabel;
    }

    public String getKoreanLabel() {
        return koreanLabel;
    }
}
