package com.interview.assistant.service;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolRegistryServiceTest {

    private final ToolRegistryService registry = new ToolRegistryService();

    @Test
    void shouldRequireExplicitPermissionsForToolScopes() {
        assertTrue(registry.canUseScope("interview", Set.of("interview.experiences.read")));
        assertTrue(registry.canUseScope("algorithm", Set.of("algorithm.questions.read")));
        assertFalse(registry.canUseScope("code", Set.of("interview.experiences.read")));
        assertTrue(registry.canUseScope("code", Set.of("code.execute")));
        assertTrue(registry.requiresApproval("code_run"));
        assertFalse(registry.requiresApproval("interview_search"));
        assertTrue(registry.list().size() >= 6);
    }
}
