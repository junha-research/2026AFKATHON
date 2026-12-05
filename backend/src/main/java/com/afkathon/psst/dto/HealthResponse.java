package com.afkathon.psst.dto;

public record HealthResponse(
        String status,
        String serviceName,
        String serviceVersion,
        String aiMode,
        String slotSchemaVersion,
        String rubricSchemaVersion,
        boolean rateLimitEnabled,
        String exportStorageDir,
        String timestamp
) {}
