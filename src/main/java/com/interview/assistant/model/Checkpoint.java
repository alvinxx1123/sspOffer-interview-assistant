package com.interview.assistant.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class Checkpoint {

    private String id = UUID.randomUUID().toString();
    private AgentStep step;
    private AgentStep resumeStep;
    private String reason;
    private InterviewState interviewState;
    private Map<String, Object> data = new LinkedHashMap<>();
    private boolean requiresApproval;
    private boolean approved;
    private long createdAtEpochMs = System.currentTimeMillis();

    public static Checkpoint of(AgentStep step,
                                String reason,
                                InterviewState interviewState,
                                Map<String, Object> data) {
        Checkpoint checkpoint = new Checkpoint();
        checkpoint.setStep(step);
        checkpoint.setReason(reason);
        checkpoint.setInterviewState(interviewState);
        checkpoint.setData(data);
        return checkpoint;
    }

    public static Checkpoint of(AgentStep step,
                                AgentStep resumeStep,
                                String reason,
                                InterviewState interviewState,
                                Map<String, Object> data,
                                boolean requiresApproval) {
        Checkpoint checkpoint = of(step, reason, interviewState, data);
        checkpoint.setResumeStep(resumeStep);
        checkpoint.setRequiresApproval(requiresApproval);
        return checkpoint;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public AgentStep getStep() { return step; }
    public void setStep(AgentStep step) { this.step = step; }
    public AgentStep getResumeStep() { return resumeStep; }
    public void setResumeStep(AgentStep resumeStep) { this.resumeStep = resumeStep; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public InterviewState getInterviewState() { return interviewState; }
    public void setInterviewState(InterviewState interviewState) { this.interviewState = interviewState; }
    public Map<String, Object> getData() { return data; }
    public void setData(Map<String, Object> data) { this.data = data != null ? data : new LinkedHashMap<>(); }
    public boolean isRequiresApproval() { return requiresApproval; }
    public void setRequiresApproval(boolean requiresApproval) { this.requiresApproval = requiresApproval; }
    public boolean isApproved() { return approved; }
    public void setApproved(boolean approved) { this.approved = approved; }
    public long getCreatedAtEpochMs() { return createdAtEpochMs; }
    public void setCreatedAtEpochMs(long createdAtEpochMs) { this.createdAtEpochMs = createdAtEpochMs; }
}
