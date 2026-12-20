package com.interview.assistant.service;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ContextBudgetServiceTest {

    @Test
    void shouldKeepRecentMessagesWithinBudget() {
        ContextBudgetService service = new ContextBudgetService(2000, 100);
        String longText = "x".repeat(1200);
        List<ChatMessage> memory = List.of(
                UserMessage.from(longText),
                AiMessage.from(longText),
                UserMessage.from("最近回答"),
                AiMessage.from("最近追问")
        );

        var result = service.build("system prompt", memory);

        assertTrue(result.getDroppedMemoryMessages() > 0);
        assertTrue(result.getKeptMemoryMessages() > 0);
        assertEquals("SYSTEM", result.getMessages().get(0).type().name());
        assertTrue(result.getMemoryChars() <= 2000);
    }
}
