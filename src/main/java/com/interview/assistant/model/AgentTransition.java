package com.interview.assistant.model;

public class AgentTransition {

    private AgentStep from;
    private AgentStep to;
    private Condition condition = Condition.ALWAYS;
    private String description;

    public enum Condition {
        ALWAYS,
        SESSION_ACTIVE,
        SESSION_ENDED
    }

    public AgentTransition() {}

    public AgentTransition(AgentStep from, AgentStep to, Condition condition, String description) {
        this.from = from;
        this.to = to;
        this.condition = condition != null ? condition : Condition.ALWAYS;
        this.description = description;
    }

    public boolean matches(boolean sessionEnded) {
        return condition == Condition.ALWAYS
                || (condition == Condition.SESSION_ACTIVE && !sessionEnded)
                || (condition == Condition.SESSION_ENDED && sessionEnded);
    }

    public AgentStep getFrom() { return from; }
    public void setFrom(AgentStep from) { this.from = from; }
    public AgentStep getTo() { return to; }
    public void setTo(AgentStep to) { this.to = to; }
    public Condition getCondition() { return condition; }
    public void setCondition(Condition condition) { this.condition = condition != null ? condition : Condition.ALWAYS; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
