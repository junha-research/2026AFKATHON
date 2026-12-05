package com.afkathon.psst.fe.dto;

import java.util.List;

public record GeneratePsstRequest(
        String projectTitle,
        String ideaInput,
        List<FePsstSlot> slots
) {}
