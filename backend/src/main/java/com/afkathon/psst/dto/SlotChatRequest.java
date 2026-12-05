package com.afkathon.psst.dto;

import com.afkathon.psst.model.ChatMessage;
import com.afkathon.psst.model.SlotItem;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SlotChatRequest(
        @NotBlank(message = "사업 아이디어 원문이 필요합니다.")
        String idea,
        @NotEmpty(message = "현재 슬롯 목록이 비어 있습니다.")
        List<SlotItem> slots,
        List<ChatMessage> chatHistory,
        @NotBlank(message = "답변 내용을 입력해 주세요.")
        @Size(max = 4000, message = "메시지는 최대 4,000자까지 입력할 수 있습니다.")
        String userMessage,
        String targetSlotId
) {}
