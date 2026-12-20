package com.interview.assistant.capability;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodeExecutionCapabilityTest {

    @Test
    void unapprovedExecutionShouldBeDeniedBeforeCallingExecutor() {
        CodeExecutionCapability capability = new CodeExecutionCapability(null);

        var result = capability.run("java", "class Main {}");

        assertEquals("error", result.getStatus());
        assertTrue(result.getMessage().contains("审批") || result.getMessage().contains("确认"));
    }
}
