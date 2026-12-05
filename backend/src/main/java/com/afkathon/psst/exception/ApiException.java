package com.afkathon.psst.exception;

import org.springframework.http.HttpStatus;

import java.util.List;

public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final boolean retryable;
    private final List<String> hints;
    private final String retryAfter;

    public ApiException(HttpStatus status, String code, String message, boolean retryable, List<String> hints) {
        this(status, code, message, retryable, hints, null);
    }

    public ApiException(HttpStatus status, String code, String message, boolean retryable, List<String> hints, String retryAfter) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryable = retryable;
        this.hints = hints == null ? List.of() : List.copyOf(hints);
        this.retryAfter = (retryAfter == null || retryAfter.isBlank()) ? null : retryAfter.trim();
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public boolean isRetryable() {
        return retryable;
    }

    public List<String> getHints() {
        return hints;
    }

    public String getRetryAfter() {
        return retryAfter;
    }
}
