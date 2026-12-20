package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

public class AgentStateGraph {

    private final AgentStep entryStep;
    private final List<AgentTransition> transitions;

    public AgentStateGraph(AgentStep entryStep, List<AgentTransition> transitions) {
        this.entryStep = entryStep;
        this.transitions = transitions != null ? List.copyOf(transitions) : List.of();
    }

    public static AgentStateGraph interviewerOrchestrator() {
        List<AgentTransition> edges = new ArrayList<>();
        edges.add(edge(AgentStep.INITIALIZE_RUN, AgentStep.DETECT_INTENT, AgentTransition.Condition.ALWAYS, "start intent detection"));
        edges.add(edge(AgentStep.DETECT_INTENT, AgentStep.ASSESS_ANSWER, AgentTransition.Condition.ALWAYS, "score answer when needed"));
        edges.add(edge(AgentStep.ASSESS_ANSWER, AgentStep.APPLY_TURN_DECISION, AgentTransition.Condition.ALWAYS, "apply interview flow policy"));
        edges.add(edge(AgentStep.APPLY_TURN_DECISION, AgentStep.RETRIEVE_CONTEXT, AgentTransition.Condition.ALWAYS, "retrieve turn context"));
        edges.add(edge(AgentStep.RETRIEVE_CONTEXT, AgentStep.COMPLETE_RUN, AgentTransition.Condition.SESSION_ENDED, "end session without generation"));
        edges.add(edge(AgentStep.RETRIEVE_CONTEXT, AgentStep.BUILD_PROMPT, AgentTransition.Condition.SESSION_ACTIVE, "build prompt for active session"));
        edges.add(edge(AgentStep.BUILD_PROMPT, AgentStep.APPLY_CONTEXT_BUDGET, AgentTransition.Condition.ALWAYS, "trim prompt and memory"));
        edges.add(edge(AgentStep.APPLY_CONTEXT_BUDGET, AgentStep.GENERATE_REPLY, AgentTransition.Condition.ALWAYS, "call chat model"));
        edges.add(edge(AgentStep.GENERATE_REPLY, AgentStep.COMPLETE_RUN, AgentTransition.Condition.ALWAYS, "finish run"));
        return new AgentStateGraph(AgentStep.INITIALIZE_RUN, edges);
    }

    private static AgentTransition edge(AgentStep from,
                                        AgentStep to,
                                        AgentTransition.Condition condition,
                                        String description) {
        return new AgentTransition(from, to, condition, description);
    }

    public AgentStep nextStep(AgentStep completedStep, boolean sessionEnded) {
        for (AgentTransition transition : transitions) {
            if (transition.getFrom() == completedStep && transition.matches(sessionEnded)) {
                return transition.getTo();
            }
        }
        return null;
    }

    public AgentStep getEntryStep() { return entryStep; }
    public List<AgentTransition> getTransitions() { return transitions; }
}
