package com.interview.assistant.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentRunStateTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldTrackStepResultsAndCheckpointsForReplay() throws Exception {
        InterviewState interviewState = new InterviewState();
        interviewState.setSessionId("sess-1");
        interviewState.setCurrentQuestionOrder(2);

        AgentRunState runState = AgentRunState.start("trace-1", "chat-session", "sess-1", "interviewer_orchestrator");
        runState.addStepResult(StepResult.succeeded(
                AgentStep.DETECT_INTENT,
                "intent detected",
                Map.of("intent", "ANSWER")
        ));
        runState.addCheckpoint(Checkpoint.of(
                AgentStep.APPLY_TURN_DECISION,
                "state_after_turn_decision",
                interviewState,
                Map.of("currentQuestionOrder", 2)
        ));
        runState.complete();

        JsonNode node = objectMapper.readTree(objectMapper.writeValueAsString(runState));

        assertEquals(AgentRunState.Status.COMPLETED, runState.getStatus());
        assertEquals(AgentStep.COMPLETE_RUN, runState.getCurrentStep());
        assertEquals(1, runState.getStepResults().size());
        assertEquals(1, runState.getCheckpoints().size());
        assertEquals("ANSWER", node.path("stepResults").get(0).path("output").path("intent").asText());
        assertEquals(2, node.path("checkpoints").get(0).path("interviewState").path("currentQuestionOrder").asInt());
        assertTrue(node.path("updatedAtEpochMs").asLong() >= node.path("startedAtEpochMs").asLong());
    }

    @Test
    void shouldMarkFailedStepAsFailedRun() {
        AgentRunState runState = AgentRunState.start("trace-2", "chat-session", "sess-2", "interviewer_orchestrator");

        runState.addStepResult(StepResult.failed(
                AgentStep.GENERATE_REPLY,
                "generation failed",
                "model timeout",
                Map.of()
        ));

        assertEquals(AgentRunState.Status.FAILED, runState.getStatus());
        assertEquals(AgentStep.GENERATE_REPLY, runState.getCurrentStep());
        assertEquals("model timeout", runState.getErrorMessage());
    }

    @Test
    void shouldTrackPauseResumeAndApprovalMetadata() {
        AgentRunState runState = AgentRunState.start("trace-3", "chat-session", "sess-3", "interviewer_orchestrator");

        runState.addStepResult(StepResult.paused(
                AgentStep.GENERATE_REPLY,
                "paused",
                Map.of("resumeStep", AgentStep.GENERATE_REPLY.name())
        ));
        runState.pause(AgentStep.GENERATE_REPLY, "manual_pause");

        assertEquals(AgentRunState.Status.PAUSED, runState.getStatus());
        assertEquals(AgentStep.GENERATE_REPLY, runState.getResumeStep());
        assertEquals("manual_pause", runState.getPauseReason());

        runState.waitForApproval(AgentStep.GENERATE_REPLY, "approval-1", "needs human check");
        assertEquals(AgentRunState.Status.WAITING_APPROVAL, runState.getStatus());
        assertEquals("approval-1", runState.getPendingApprovalId());

        runState.resume();
        assertEquals(AgentRunState.Status.RUNNING, runState.getStatus());
        assertEquals(null, runState.getPendingApprovalId());
    }
}
