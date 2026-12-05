package com.afkathon.psst.service.ai;

import com.afkathon.psst.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class AiEngineRouter {

    private static final Logger log = LoggerFactory.getLogger(AiEngineRouter.class);

    private final AppProperties appProperties;
    private final GeminiAiEngine geminiAiEngine;
    private final MockAiEngine mockAiEngine;

    public AiEngineRouter(
            AppProperties appProperties,
            GeminiAiEngine geminiAiEngine,
            MockAiEngine mockAiEngine
    ) {
        this.appProperties = appProperties;
        this.geminiAiEngine = geminiAiEngine;
        this.mockAiEngine = mockAiEngine;
        log.info("AI Engine Router initialized: configuredMode={}, hasGeminiApiKey={}, activeMode={}",
                appProperties.getAi().getMode(),
                appProperties.getAi().getGemini().hasApiKey(),
                activeMode());
    }

    public AiEngine resolve() {
        return useGemini() ? geminiAiEngine : mockAiEngine;
    }

    public String activeMode() {
        String mode = appProperties.getAi().getMode();
        if ("ai-server".equalsIgnoreCase(mode) || ("auto".equalsIgnoreCase(mode) && appProperties.getAi().hasServerUrl())) {
            return "ai-server";
        }
        return useGemini() ? "gemini" : "mock";
    }

    private boolean useGemini() {
        String mode = appProperties.getAi().getMode();
        if ("mock".equalsIgnoreCase(mode)) {
            return false;
        }
        if ("gemini".equalsIgnoreCase(mode)) {
            return true;
        }
        // auto (default): GEMINI_API_KEY가 있으면 Gemini, 없으면 Mock 폴백
        return appProperties.getAi().getGemini().hasApiKey();
    }
}
