package com.interview.assistant.service;

import com.interview.assistant.model.ContextBudgetResult;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
public class ContextBudgetService {

    private final int maxChars;
    private final int minMemoryChars;

    public ContextBudgetService(@Value("${app.context.max-chars:12000}") int maxChars,
                                @Value("${app.context.min-memory-chars:1200}") int minMemoryChars) {
        this.maxChars = Math.max(2000, maxChars);
        this.minMemoryChars = Math.max(0, minMemoryChars);
    }

    public ContextBudgetResult build(String systemText, List<ChatMessage> memoryMessages) {
        String safeSystem = systemText != null ? systemText : "";
        int systemChars = safeSystem.length();
        int memoryBudget = Math.max(minMemoryChars, maxChars - systemChars);

        List<ChatMessage> kept = new ArrayList<>();
        int used = 0;
        List<ChatMessage> source = memoryMessages != null ? memoryMessages : List.of();
        for (int i = source.size() - 1; i >= 0; i--) {
            ChatMessage msg = source.get(i);
            int chars = messageText(msg).length();
            if (!kept.isEmpty() && used + chars > memoryBudget) {
                break;
            }
            if (used + chars <= memoryBudget || kept.isEmpty()) {
                kept.add(msg);
                used += chars;
            }
        }
        Collections.reverse(kept);

        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from(safeSystem));
        messages.addAll(kept);
        return new ContextBudgetResult(
                messages,
                maxChars,
                systemChars,
                used,
                kept.size(),
                Math.max(0, source.size() - kept.size())
        );
    }

    private String messageText(ChatMessage message) {
        if (message == null) return "";
        if (message instanceof UserMessage user) {
            return user.text();
        }
        if (message instanceof AiMessage ai) {
            return ai.text() != null ? ai.text() : "";
        }
        if (message instanceof SystemMessage system) {
            return system.text();
        }
        return message.toString();
    }
}
