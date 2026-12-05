package com.afkathon.psst.dto;

import jakarta.validation.constraints.Size;

public record SlotExtractRequest(
        @Size(max = 8000, message = "아이디어는 최대 8,000자까지 입력할 수 있습니다.")
        String idea,
        String targetProgram,
        @Size(max = 4000, message = "추가 배경 정보는 최대 4,000자까지 입력할 수 있습니다.")
        String additionalContext
) {}
