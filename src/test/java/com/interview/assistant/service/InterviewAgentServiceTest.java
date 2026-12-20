package com.interview.assistant.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InterviewAgentServiceTest {

    @Test
    void questionPromptShouldUsePositionAndInterviewStage() {
        InterviewAgentService service = new InterviewAgentService(null, null, null, null, null, null, null);

        String prompt = ReflectionTestUtils.invokeMethod(service, "buildDeepQuestionUserPrompt",
                "腾讯", "WXG", "后端开发", "二面",
                "实习", "项目", "八股", "大模型", "算法",
                "简历", "画像", "技能", "原文");

        assertTrue(prompt.contains("腾讯 / WXG / 后端开发 / 二面"));
        assertFalse(prompt.contains("{{stage}}"));
        assertFalse(prompt.contains("{{position}}"));
    }
}
