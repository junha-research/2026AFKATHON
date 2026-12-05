package com.afkathon.psst.exception;

import org.springframework.http.HttpStatus;

import java.util.List;

public class AiProviderException extends ApiException {

    public AiProviderException(String code, String message, boolean retryable) {
        super(HttpStatus.BAD_GATEWAY, code, message, retryable, List.of(
                "기존 입력과 슬롯 데이터는 브라우저에 안전하게 보존됩니다.",
                "잠시 후 해당 단계만 다시 시도해 주세요."
        ));
    }

    public AiProviderException(String code, String message, boolean retryable, Throwable cause) {
        super(HttpStatus.BAD_GATEWAY, code, message, retryable, List.of(
                "기존 입력과 슬롯 데이터는 브라우저에 안전하게 보존됩니다.",
                "잠시 후 해당 단계만 다시 시도해 주세요."
        ));
        initCause(cause);
    }
}
