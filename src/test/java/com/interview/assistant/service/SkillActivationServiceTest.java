package com.interview.assistant.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillActivationServiceTest {

    private final SkillActivationService service = new SkillActivationService(
            new SkillPackService(new SkillRegistryService())
    );

    @Test
    void shouldActivateAlgorithmSkillAndToolsForAlgorithmPractice() {
        var skills = service.activateForTools("给我一道中等难度算法题");

        assertTrue(skills.getSkillIds().contains("algorithm-practice-skill"));
        assertTrue(skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_ALGORITHM));
        assertFalse(skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_CODE));
        assertTrue(skills.getPromptAddendum().contains("listAlgorithmQuestions"));
    }

    @Test
    void shouldActivateCodeExecutionOnlyForExplicitRunRequests() {
        var skills = service.activateForTools("帮我运行这段 Java 代码，看看 stdout 是什么");

        assertTrue(skills.getSkillIds().contains("code-execution-skill"));
        assertTrue(skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_CODE));
        assertTrue(skills.getPromptAddendum().contains("runCode"));
    }

    @Test
    void shouldActivateInterviewAndEvaluationSkillsTogether() {
        var skills = service.activateForTools("帮我复盘这段面试回答，点评不足和改进建议");

        assertTrue(skills.getSkillIds().contains("interview-flow-skill"));
        assertTrue(skills.getSkillIds().contains("interview-evaluation-skill"));
        assertTrue(skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_INTERVIEW));
        assertTrue(skills.getPromptAddendum().contains("亮点和不足要具体"));
    }

    @Test
    void shouldDefaultToInterviewScopeForGenericQuestions() {
        var skills = service.activateForTools("我应该怎么准备");

        assertTrue(skills.getSkillIds().contains("interview-flow-skill"));
        assertTrue(skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_INTERVIEW));
    }
}
