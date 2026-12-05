package com.afkathon.psst.dto;

public record StreamEvent(
        String type,
        String stage,
        int progressPercent,
        String message,
        Object data
) {
    public static StreamEvent progress(String stage, int progressPercent, String message) {
        return new StreamEvent("progress", stage, progressPercent, message, null);
    }

    public static StreamEvent chunk(String stage, int progressPercent, String message, Object partialData) {
        return new StreamEvent("chunk", stage, progressPercent, message, partialData);
    }

    public static StreamEvent result(Object finalData) {
        return new StreamEvent("result", "COMPLETED", 100, "처리가 완료되었습니다.", finalData);
    }

    public static StreamEvent error(String code, String message, boolean retryable) {
        return new StreamEvent("error", "FAILED", 0, message, new StreamErrorData(code, message, retryable));
    }

    public record StreamErrorData(String code, String message, boolean retryable) {}
}
