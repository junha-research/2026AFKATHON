package com.afkathon.psst.dto;

public record SavedFileInfo(
        String fileName,
        String format,
        long sizeBytes,
        String relativePath,
        String downloadUrl,
        String createdAt
) {}
