package com.interview.assistant.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmConfigTest {

    @Test
    void shouldStartWithoutKeyAndExposeUnavailableState() {
        LlmConfig config = new LlmConfig();
        ReflectionTestUtils.setField(config, "llmApiKey", "");
        ReflectionTestUtils.setField(config, "zhipuApiKey", "");

        assertFalse(config.isConfigured());
        assertEquals("deepseek-v4-flash", ReflectionTestUtils.invokeMethod(config, "primaryModel"));
    }

    @Test
    void scenarioModelsShouldInheritCustomPrimaryModel() {
        LlmConfig config = new LlmConfig();
        ReflectionTestUtils.setField(config, "llmApiKey", "test-key");
        ReflectionTestUtils.setField(config, "llmModel", "trial-model");

        assertTrue(config.isConfigured());
        assertEquals("trial-model", ReflectionTestUtils.invokeMethod(config, "primaryModel"));
        assertEquals("trial-model", ReflectionTestUtils.invokeMethod(config, "questionModelName"));
        assertEquals("trial-model", ReflectionTestUtils.invokeMethod(config, "chatModelName"));
        assertEquals("trial-model", ReflectionTestUtils.invokeMethod(config, "replayModelName"));

        ReflectionTestUtils.setField(config, "llmChatModel", "fast-chat");
        assertEquals("fast-chat", ReflectionTestUtils.invokeMethod(config, "chatModelName"));
        assertEquals("trial-model", ReflectionTestUtils.invokeMethod(config, "questionModelName"));
    }
}
