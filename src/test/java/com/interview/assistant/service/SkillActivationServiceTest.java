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
        assertTrue(skills.getPermissions().contains("code.execute"));
        assertTrue(skills.getReasons().stream().anyMatch(reason -> reason.contains("code-execution-skill")));
        assertTrue(skills.getPromptAddendum().contains("runCode"));
    }

    @Test
    void shouldNotActivateCodeExecutionWhenUserExplicitlyRefusesIt() {
        var skills = service.activateForTools("不要运行代码，只解释报错");

        assertFalse(skills.getSkillIds().contains("code-execution-skill"));
        assertFalse(skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_CODE));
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
    void everyManifestExampleShouldActivateItsOwnSkill() {
        var skillPackService = new SkillPackService(new SkillRegistryService());
        for (var manifest : skillPackService.listManifests()) {
            for (String example : manifest.getExamples()) {
                var skills = service.activateForTools(example);
                assertTrue(skills.getSkillIds().contains(manifest.getName()),
                        "示例未能触发技能 " + manifest.getName() + ": " + example);
            }
        }
    }

    @Test
    void shouldDefaultToInterviewScopeForGenericQuestions() {
        var skills = service.activateForTools("我应该怎么准备");

        assertTrue(skills.getSkillIds().contains("interview-flow-skill"));
        assertTrue(skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_INTERVIEW));
    }
}
