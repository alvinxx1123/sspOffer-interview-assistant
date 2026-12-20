package com.interview.assistant.model;

public enum AgentStep {
    INITIALIZE_RUN,
    DETECT_INTENT,
    ASSESS_ANSWER,
    APPLY_TURN_DECISION,
    RETRIEVE_CONTEXT,
    BUILD_PROMPT,
    APPLY_CONTEXT_BUDGET,
    GENERATE_REPLY,
    COMPLETE_RUN
}
