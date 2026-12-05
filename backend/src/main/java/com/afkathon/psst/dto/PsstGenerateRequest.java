package com.afkathon.psst.dto;

import com.afkathon.psst.model.SlotItem;
import com.afkathon.psst.model.SourceCitation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record PsstGenerateRequest(
        String projectTitle,
        String targetProgram,
        @NotBlank(message = "사업 아이디어 원문이 필요합니다.")
        String idea,
        @NotEmpty(message = "PSST 슬롯 데이터가 필요합니다.")
        List<SlotItem> slots,
        List<SourceCitation> extraCitations
) {}
