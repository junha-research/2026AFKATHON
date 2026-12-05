package com.afkathon.psst.dto;

import com.afkathon.psst.model.PsstDocument;
import jakarta.validation.constraints.NotNull;

public record ExportDocumentRequest(
        @NotNull(message = "내보낼 PSST 사업계획서 문서가 필요합니다.")
        PsstDocument document,
        String customFileName
) {}
