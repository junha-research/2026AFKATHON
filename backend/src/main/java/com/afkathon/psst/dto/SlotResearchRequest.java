package com.afkathon.psst.dto;

import com.afkathon.psst.model.SlotItem;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SlotResearchRequest(
        @NotBlank(message = "사업 아이디어 원문이 필요합니다.")
        String idea,
        @NotBlank(message = "조사 대상 슬롯 ID가 필요합니다.")
        String slotId,
        List<SlotItem> slots,
        @Size(max = 300, message = "검색 질의는 최대 300자까지 입력할 수 있습니다.")
        String customQuery
) {}
