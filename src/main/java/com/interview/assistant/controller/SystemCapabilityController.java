package com.interview.assistant.controller;

import com.interview.assistant.config.LlmConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class SystemCapabilityController {
    private final LlmConfig llmConfig;
    private final boolean ocrConfigured;

    public SystemCapabilityController(LlmConfig llmConfig,
                                      @Value("${app.ocr.api-key:${zhipu.apiKey:}}") String ocrKey) {
        this.llmConfig = llmConfig;
        this.ocrConfigured = !ocrKey.isBlank();
    }

    @GetMapping("/api/system/capabilities")
    public Map<String, Boolean> capabilities() {
        return Map.of("ai", llmConfig.isConfigured(), "ocr", ocrConfigured);
    }
}
