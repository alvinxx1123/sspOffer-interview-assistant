package com.interview.assistant.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentStateGraphTest {

    @Test
    void shouldExposeInterviewerOrchestratorTransitions() {
        AgentStateGraph graph = AgentStateGraph.interviewerOrchestrator();

        assertEquals(AgentStep.INITIALIZE_RUN, graph.getEntryStep());
        assertEquals(AgentStep.DETECT_INTENT, graph.nextStep(AgentStep.INITIALIZE_RUN, false));
        assertEquals(AgentStep.BUILD_PROMPT, graph.nextStep(AgentStep.RETRIEVE_CONTEXT, false));
        assertEquals(AgentStep.COMPLETE_RUN, graph.nextStep(AgentStep.RETRIEVE_CONTEXT, true));
        assertTrue(graph.getTransitions().stream().anyMatch(t ->
                t.getFrom() == AgentStep.APPLY_CONTEXT_BUDGET && t.getTo() == AgentStep.GENERATE_REPLY));
    }
}
