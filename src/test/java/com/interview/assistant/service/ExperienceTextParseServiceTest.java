package com.interview.assistant.service;

import com.interview.assistant.capability.ExperienceCleaningCapability;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExperienceTextParseServiceTest {

    private final SkillPackService skillPackService = new SkillPackService(new SkillRegistryService());

    @Test
    void modelParsingShouldNormalizeQuestionLines() {
        ChatLanguageModel fake = messages -> Response.from(AiMessage.from("""
                {"company":"字节跳动","department":"基础架构","position":"后端","type":"校招",
                 "content":"一面面经","baguQuestions":"1. Redis 如何保证一致性？\\n\\n2. MySQL 索引失效场景",
                 "llmQuestions":"RAG 原理\u2028微调区别","algorithmQuestions":"反转链表","algorithmLink":""}
                """));
        ExperienceTextParseService service = new ExperienceTextParseService(fake, skillPackService,
                new ExperienceCleaningCapability());

        Map<String, Object> parsed = service.parse("字节跳动基础架构一面");

        assertEquals("字节跳动", parsed.get("company"));
        assertEquals("model", parsed.get("parseMode"));
        assertTrue(String.valueOf(parsed.get("baguQuestions")).contains("Redis 如何保证一致性？"));
        assertTrue(String.valueOf(parsed.get("llmQuestions")).contains("微调区别"));
    }

    @Test
    void modelFailureShouldFallbackToOriginalTextAndRules() {
        ChatLanguageModel unavailable = messages -> {
            throw new IllegalStateException("AI 功能未配置");
        };
        ExperienceTextParseService service = new ExperienceTextParseService(unavailable, skillPackService,
                new ExperienceCleaningCapability());

        Map<String, Object> parsed = service.parse("""
                字节跳动后端一面
                1. Redis 如何保证缓存一致性？
                2. 算法：反转链表
                """);

        assertEquals("heuristic", parsed.get("parseMode"));
        assertEquals("字节跳动", parsed.get("company"));
        assertEquals("字节跳动后端一面\n1. Redis 如何保证缓存一致性？\n2. 算法：反转链表", parsed.get("content"));
        assertTrue(String.valueOf(parsed.get("baguQuestions")).contains("Redis 如何保证缓存一致性"));
        assertTrue(String.valueOf(parsed.get("algorithmQuestions")).contains("反转链表"));
    }
}
