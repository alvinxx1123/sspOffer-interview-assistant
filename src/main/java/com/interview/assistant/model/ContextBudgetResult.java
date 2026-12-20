package com.interview.assistant.model;

import dev.langchain4j.data.message.ChatMessage;

import java.util.List;

public class ContextBudgetResult {

    private final List<ChatMessage> messages;
    private final int budgetChars;
    private final int systemChars;
    private final int memoryChars;
    private final int keptMemoryMessages;
    private final int droppedMemoryMessages;

    public ContextBudgetResult(List<ChatMessage> messages,
                               int budgetChars,
                               int systemChars,
                               int memoryChars,
                               int keptMemoryMessages,
                               int droppedMemoryMessages) {
        this.messages = messages;
        this.budgetChars = budgetChars;
        this.systemChars = systemChars;
        this.memoryChars = memoryChars;
        this.keptMemoryMessages = keptMemoryMessages;
        this.droppedMemoryMessages = droppedMemoryMessages;
    }

    public List<ChatMessage> getMessages() { return messages; }
    public int getBudgetChars() { return budgetChars; }
    public int getSystemChars() { return systemChars; }
    public int getMemoryChars() { return memoryChars; }
    public int getKeptMemoryMessages() { return keptMemoryMessages; }
    public int getDroppedMemoryMessages() { return droppedMemoryMessages; }
}
