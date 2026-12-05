package com.afkathon.psst.fe.dto;

public record ResearchSlotRequest(
        FePsstSlot slot,
        String idea
) {}
