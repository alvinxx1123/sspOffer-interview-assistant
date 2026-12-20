package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

public class AgentRunState {

    private String traceId;
    private String surface;
    private String sessionId;
    private String agentName;
    private Status status = Status.RUNNING;
    private AgentStep currentStep;
    private List<StepResult> stepResults = new ArrayList<>();
    private List<Checkpoint> checkpoints = new ArrayList<>();
    private AgentStep resumeStep;
    private String pauseReason;
    private String pendingApprovalId;
    private String errorMessage;
    private long startedAtEpochMs = System.currentTimeMillis();
    private long updatedAtEpochMs = startedAtEpochMs;

    public enum Status {
        RUNNING,
        PAUSED,
        WAITING_APPROVAL,
        COMPLETED,
        FAILED
    }

    public static AgentRunState start(String traceId, String surface, String sessionId, String agentName) {
        AgentRunState state = new AgentRunState();
        state.setTraceId(traceId);
        state.setSurface(surface);
        state.setSessionId(sessionId);
        state.setAgentName(agentName);
        return state;
    }

    public void addStepResult(StepResult result) {
        if (result == null) {
            return;
        }
        stepResults.add(result);
        currentStep = result.getStep();
        updatedAtEpochMs = System.currentTimeMillis();
        if (result.getStatus() == StepResult.Status.FAILED) {
            status = Status.FAILED;
            errorMessage = result.getErrorMessage();
        } else if (result.getStatus() == StepResult.Status.PAUSED) {
            status = Status.PAUSED;
        } else if (result.getStatus() == StepResult.Status.WAITING_APPROVAL) {
            status = Status.WAITING_APPROVAL;
        }
    }

    public void addCheckpoint(Checkpoint checkpoint) {
        if (checkpoint == null) {
            return;
        }
        checkpoints.add(checkpoint);
        updatedAtEpochMs = System.currentTimeMillis();
    }

    public void complete() {
        status = Status.COMPLETED;
        currentStep = AgentStep.COMPLETE_RUN;
        resumeStep = null;
        pauseReason = null;
        pendingApprovalId = null;
        updatedAtEpochMs = System.currentTimeMillis();
    }

    public void fail(String errorMessage) {
        status = Status.FAILED;
        this.errorMessage = errorMessage;
        updatedAtEpochMs = System.currentTimeMillis();
    }

    public void pause(AgentStep step, String reason) {
        status = Status.PAUSED;
        currentStep = step;
        resumeStep = step;
        pauseReason = reason;
        updatedAtEpochMs = System.currentTimeMillis();
    }

    public void waitForApproval(AgentStep step, String approvalId, String reason) {
        status = Status.WAITING_APPROVAL;
        currentStep = step;
        resumeStep = step;
        pendingApprovalId = approvalId;
        pauseReason = reason;
        updatedAtEpochMs = System.currentTimeMillis();
    }

    public void resume() {
        status = Status.RUNNING;
        pauseReason = null;
        pendingApprovalId = null;
        updatedAtEpochMs = System.currentTimeMillis();
    }

    public String getTraceId() { return traceId; }
    public void setTraceId(String traceId) { this.traceId = traceId; }
    public String getSurface() { return surface; }
    public void setSurface(String surface) { this.surface = surface; }
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getAgentName() { return agentName; }
    public void setAgentName(String agentName) { this.agentName = agentName; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public AgentStep getCurrentStep() { return currentStep; }
    public void setCurrentStep(AgentStep currentStep) { this.currentStep = currentStep; }
    public List<StepResult> getStepResults() { return stepResults; }
    public void setStepResults(List<StepResult> stepResults) { this.stepResults = stepResults != null ? stepResults : new ArrayList<>(); }
    public List<Checkpoint> getCheckpoints() { return checkpoints; }
    public void setCheckpoints(List<Checkpoint> checkpoints) { this.checkpoints = checkpoints != null ? checkpoints : new ArrayList<>(); }
    public AgentStep getResumeStep() { return resumeStep; }
    public void setResumeStep(AgentStep resumeStep) { this.resumeStep = resumeStep; }
    public String getPauseReason() { return pauseReason; }
    public void setPauseReason(String pauseReason) { this.pauseReason = pauseReason; }
    public String getPendingApprovalId() { return pendingApprovalId; }
    public void setPendingApprovalId(String pendingApprovalId) { this.pendingApprovalId = pendingApprovalId; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public long getStartedAtEpochMs() { return startedAtEpochMs; }
    public void setStartedAtEpochMs(long startedAtEpochMs) { this.startedAtEpochMs = startedAtEpochMs; }
    public long getUpdatedAtEpochMs() { return updatedAtEpochMs; }
    public void setUpdatedAtEpochMs(long updatedAtEpochMs) { this.updatedAtEpochMs = updatedAtEpochMs; }
}
