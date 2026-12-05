package com.afkathon.psst.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ErrorResponse(
        String code,
        String message,
        boolean retryable,
        List<String> hints,
        Integer retryAfterSeconds,
        String timestamp,
        ErrorDetail error
) {
    public ErrorResponse {
        hints = hints == null ? List.of() : List.copyOf(hints);
        if (error == null) {
            error = new ErrorDetail(code, message, retryable);
        }
    }

    public ErrorResponse(
            String code,
            String message,
            boolean retryable,
            List<String> hints,
            Integer retryAfterSeconds,
            String timestamp
    ) {
        this(code, message, retryable, hints, retryAfterSeconds, timestamp, new ErrorDetail(code, message, retryable));
    }

    public record ErrorDetail(String code, String message, boolean retryable) {}
}
