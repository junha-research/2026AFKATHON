package com.afkathon.psst.dto;

import com.afkathon.psst.model.ChatMessage;
import com.afkathon.psst.model.EvaluationResult;
import com.afkathon.psst.model.PsstDocument;
import com.afkathon.psst.model.SectionCode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ChatImproveRequest(
        @NotNull(message = "수정할 PSST 사업계획서 문서가 필요합니다.")
        PsstDocument document,
        SectionCode targetSectionCode,
        @NotBlank(message = "수정 요청 내용을 입력해 주세요.")
        @Size(max = 3000, message = "수정 요청은 최대 3,000자까지 입력할 수 있습니다.")
        String instruction,
        List<ChatMessage> chatHistory,
        EvaluationResult previousEvaluation,
        Boolean autoRescore
) {
    public boolean shouldAutoRescore() {
        return autoRescore != null && autoRescore;
    }
}
