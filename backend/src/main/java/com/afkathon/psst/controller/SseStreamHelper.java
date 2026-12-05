package com.afkathon.psst.controller;

import com.afkathon.psst.dto.StreamEvent;
import com.afkathon.psst.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

final class SseStreamHelper {

    private static final Logger log = LoggerFactory.getLogger(SseStreamHelper.class);
    private static final long SSE_TIMEOUT_MS = 120_000L;

    private SseStreamHelper() {}

    @FunctionalInterface
    interface StreamTask {
        void run(SseSession session) throws Exception;
    }

    static SseEmitter execute(ExecutorService executor, StreamTask task) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        AtomicBoolean closed = new AtomicBoolean(false);
        emitter.onCompletion(() -> closed.set(true));
        emitter.onTimeout(() -> {
            closed.set(true);
            completeSafely(emitter);
        });
        emitter.onError(ex -> closed.set(true));

        SseSession session = new SseSession(emitter, closed);
        executor.submit(() -> {
            try {
                task.run(session);
            } catch (ApiException ex) {
                log.warn("SSE API exception [{}]: {}", ex.getCode(), ex.getMessage());
                session.send(StreamEvent.error(ex.getCode(), ex.getMessage(), ex.isRetryable()));
            } catch (Exception ex) {
                log.error("SSE stream error: {}", ex.getClass().getSimpleName(), ex);
                session.send(StreamEvent.error(
                        "STREAM_ERROR",
                        "처리 중 일시적 오류가 발생했습니다. 다시 시도해 주세요.",
                        true
                ));
            } finally {
                session.complete();
            }
        });
        return emitter;
    }

    static final class SseSession {
        private final SseEmitter emitter;
        private final AtomicBoolean closed;

        private SseSession(SseEmitter emitter, AtomicBoolean closed) {
            this.emitter = emitter;
            this.closed = closed;
        }

        synchronized void send(StreamEvent event) {
            if (closed.get()) {
                return;
            }
            try {
                emitter.send(SseEmitter.event()
                        .name(event.type())
                        .data(event, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException ex) {
                closed.set(true);
                log.debug("SSE client disconnected while sending {}: {}", event.type(), ex.getMessage());
            }
        }

        synchronized void complete() {
            if (closed.compareAndSet(false, true)) {
                completeSafely(emitter);
            }
        }
    }

    private static void completeSafely(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (IllegalStateException ignored) {
            // Emitter already completed or timed out
        }
    }
}
