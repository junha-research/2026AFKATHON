package com.afkathon.psst.exception;

import com.afkathon.psst.dto.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApiException(ApiException ex) {
        log.warn("API exception [{}]: {}", ex.getCode(), ex.getMessage());
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(ex.getStatus());
        if (ex.getRetryAfter() != null) {
            builder.header("Retry-After", ex.getRetryAfter());
        }
        return builder.body(new ErrorResponse(
                ex.getCode(),
                ex.getMessage(),
                ex.isRetryable(),
                ex.getHints(),
                null,
                Instant.now().toString()
        ));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<String> hints = ex.getBindingResult().getFieldErrors().stream()
                .map(this::formatFieldError)
                .toList();
        String primaryMessage = hints.isEmpty() ? "입력값이 올바르지 않습니다." : hints.getFirst();
        return ResponseEntity.badRequest().body(new ErrorResponse(
                "VALIDATION_ERROR",
                primaryMessage,
                false,
                hints,
                null,
                Instant.now().toString()
        ));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(new ErrorResponse(
                "MALFORMED_REQUEST",
                "요청 JSON 형식이 올바르지 않습니다. 필수 필드와 타입을 확인해 주세요.",
                false,
                List.of("Content-Type: application/json 헤더와 요청 본문 형식을 확인해 주세요."),
                null,
                Instant.now().toString()
        ));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(new ErrorResponse(
                "PAYLOAD_TOO_LARGE",
                "PDF 파일 용량이 서버 최대 허용 한도(20MB)를 초과했습니다.",
                false,
                List.of("20MB 이하의 PDF 파일을 업로드해 주세요."),
                null,
                Instant.now().toString()
        ));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ErrorResponse> handleMissingPart(MissingServletRequestPartException ex) {
        return ResponseEntity.badRequest().body(new ErrorResponse(
                "MISSING_FILE_PART",
                "업로드할 PDF 파일(file)이 요청에 포함되지 않았습니다.",
                false,
                List.of("multipart/form-data 형식으로 'file' 필드에 PDF를 첨부해 주세요."),
                null,
                Instant.now().toString()
        ));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(
                "NOT_FOUND",
                "요청하신 리소스 또는 API 경로를 찾을 수 없습니다.",
                false,
                List.of("/swagger-ui.html 에서 전체 API 목록을 확인할 수 있습니다."),
                null,
                Instant.now().toString()
        ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        // NFR-005: 내부 스택 트레이스·키·사용자 원문은 응답에 노출하지 않음
        log.error("Unhandled exception: {}", ex.getClass().getSimpleName(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ErrorResponse(
                "INTERNAL_SERVER_ERROR",
                "요청 처리 중 일시적인 오류가 발생했습니다. 기존 작업 내용은 유지되므로 해당 단계를 다시 시도해 주세요.",
                true,
                List.of("잠시 후 다시 시도해 주세요."),
                null,
                Instant.now().toString()
        ));
    }

    private String formatFieldError(FieldError fe) {
        return fe.getDefaultMessage() != null ? fe.getDefaultMessage() : fe.getField() + " 값이 올바르지 않습니다.";
    }
}
