package com.interview.assistant.model;

public class AgentRuntimeOptions {

    private AgentStep pauseBeforeStep;
    private AgentStep approvalRequiredBeforeStep;
    private String approvalReason;

    public static AgentRuntimeOptions none() {
        return new AgentRuntimeOptions();
    }

    public boolean shouldPauseBefore(AgentStep step) {
        return pauseBeforeStep != null && pauseBeforeStep == step;
    }

    public boolean requiresApprovalBefore(AgentStep step) {
        return approvalRequiredBeforeStep != null && approvalRequiredBeforeStep == step;
    }

    public AgentStep getPauseBeforeStep() { return pauseBeforeStep; }
    public void setPauseBeforeStep(AgentStep pauseBeforeStep) { this.pauseBeforeStep = pauseBeforeStep; }
    public AgentStep getApprovalRequiredBeforeStep() { return approvalRequiredBeforeStep; }
    public void setApprovalRequiredBeforeStep(AgentStep approvalRequiredBeforeStep) { this.approvalRequiredBeforeStep = approvalRequiredBeforeStep; }
    public String getApprovalReason() { return approvalReason; }
    public void setApprovalReason(String approvalReason) { this.approvalReason = approvalReason; }
}
