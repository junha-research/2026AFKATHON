package com.afkathon.psst.model;

/**
 * FR-003 & NFR-002: 출처 신뢰도 배지
 */
public enum ConfidenceBadge {
    VERIFIED_SOURCE("[출처 확인됨]"),
    ESTIMATED("[추정치]"),
    USER_INPUT_REQUIRED("[사용자 입력 필요]"),
    USER_PROVIDED("[사용자 입력]");

    private final String label;

    ConfidenceBadge(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
