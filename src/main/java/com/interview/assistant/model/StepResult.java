package com.interview.assistant.model;

import java.util.LinkedHashMap;
import java.util.Map;

public class StepResult {

    private AgentStep step;
    private Status status = Status.SUCCEEDED;
    private String summary;
    private Map<String, Object> output = new LinkedHashMap<>();
    private String errorMessage;
    private long createdAtEpochMs = System.currentTimeMillis();

    public enum Status {
        SUCCEEDED,
        SKIPPED,
        FAILED,
        PAUSED,
        WAITING_APPROVAL
    }

    public static StepResult succeeded(AgentStep step, String summary, Map<String, Object> output) {
        StepResult result = new StepResult();
        result.setStep(step);
        result.setStatus(Status.SUCCEEDED);
        result.setSummary(summary);
        result.setOutput(output);
        return result;
    }

    public static StepResult skipped(AgentStep step, String summary, Map<String, Object> output) {
        StepResult result = new StepResult();
        result.setStep(step);
        result.setStatus(Status.SKIPPED);
        result.setSummary(summary);
        result.setOutput(output);
        return result;
    }

    public static StepResult failed(AgentStep step, String summary, String errorMessage, Map<String, Object> output) {
        StepResult result = new StepResult();
        result.setStep(step);
        result.setStatus(Status.FAILED);
        result.setSummary(summary);
        result.setErrorMessage(errorMessage);
        result.setOutput(output);
        return result;
    }

    public static StepResult paused(AgentStep step, String summary, Map<String, Object> output) {
        StepResult result = new StepResult();
        result.setStep(step);
        result.setStatus(Status.PAUSED);
        result.setSummary(summary);
        result.setOutput(output);
        return result;
    }

    public static StepResult waitingApproval(AgentStep step, String summary, Map<String, Object> output) {
        StepResult result = new StepResult();
        result.setStep(step);
        result.setStatus(Status.WAITING_APPROVAL);
        result.setSummary(summary);
        result.setOutput(output);
        return result;
    }

    public AgentStep getStep() { return step; }
    public void setStep(AgentStep step) { this.step = step; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public Map<String, Object> getOutput() { return output; }
    public void setOutput(Map<String, Object> output) { this.output = output != null ? output : new LinkedHashMap<>(); }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public long getCreatedAtEpochMs() { return createdAtEpochMs; }
    public void setCreatedAtEpochMs(long createdAtEpochMs) { this.createdAtEpochMs = createdAtEpochMs; }
}
