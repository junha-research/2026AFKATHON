package com.afkathon.psst.fe.dto;

import java.util.List;

public record ChatSlotRequest(
        String userText,
        String activeSlotId,
        List<FePsstSlot> slots
) {}
