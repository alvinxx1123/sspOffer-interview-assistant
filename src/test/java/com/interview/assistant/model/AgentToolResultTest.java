package com.interview.assistant.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AgentToolResultTest {

    @Test
    void shouldOmitUnsetOptionalFieldsToMatchOutputSchema() throws Exception {
        AgentToolResult result = AgentToolResult.ok("test", "message");

        String json = result.toJson(new ObjectMapper());

        assertFalse(json.contains("\"title\""));
        assertFalse(json.contains("\"text\""));
    }

    @Test
    void shouldSerializeStructuredLinksAndItems() throws Exception {
        AgentToolResult result = AgentToolResult.ok("algorithm_question", "本地题库已找到该题。")
                .withTitle("LRU 缓存")
                .withText("设计并实现 LRU 缓存。")
                .addLink("LRU 缓存", "http://localhost:8080/ide?questionId=1", "local_ide")
                .addItem(Map.of("title", "LRU 缓存", "difficulty", "medium"));

        String json = result.toJson(new ObjectMapper());
        AgentToolResult parsed = new ObjectMapper().readValue(json, AgentToolResult.class);

        assertEquals("algorithm_question", parsed.getType());
        assertEquals("ok", parsed.getStatus());
        assertEquals(1, parsed.getLinks().size());
        assertEquals("http://localhost:8080/ide?questionId=1", parsed.getLinks().get(0).url());
        assertTrue(parsed.toDisplayText().contains("本地题库已找到该题。"));
        assertTrue(parsed.toDisplayText().contains("LRU 缓存"));
    }
}
