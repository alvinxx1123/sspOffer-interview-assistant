package com.interview.assistant.model;

public class StructuredAssistantReply {

    private String reply;
    private AgentToolResult structured;
    private String traceId;

    public StructuredAssistantReply() {}

    public StructuredAssistantReply(String reply, AgentToolResult structured, String traceId) {
        this.reply = reply;
        this.structured = structured;
        this.traceId = traceId;
    }

    public static StructuredAssistantReply of(String reply, AgentToolResult structured, String traceId) {
        return new StructuredAssistantReply(reply, structured, traceId);
    }

    public String getReply() { return reply; }
    public void setReply(String reply) { this.reply = reply; }
    public AgentToolResult getStructured() { return structured; }
    public void setStructured(AgentToolResult structured) { this.structured = structured; }
    public String getTraceId() { return traceId; }
    public void setTraceId(String traceId) { this.traceId = traceId; }
}
