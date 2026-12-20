package com.interview.assistant.service;

import com.interview.assistant.model.InterviewPlan;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InterviewPlanServiceTest {

    private final InterviewPlanService service = new InterviewPlanService(new com.interview.assistant.capability.ResumeGroundingCapability());

    @Test
    void buildPlan_shouldParseQuestionsIntoStructuredItems() {
        String questions = """
                1. 说一下你在上一段实习里负责的核心模块和产出
                2. 这段实习里你碰到的最大难点是什么，怎么解决的
                3. 你这个项目为什么选 Redis 做缓存，而不是本地缓存
                4. 你的项目里是怎么做高并发和稳定性的
                5. 讲一下 HashMap 扩容和并发下的问题
                6. 说一下 MySQL 索引失效的常见场景
                7. 你做 RAG 时召回和重排是怎么设计的
                8. 如果让你手写 LRU，你会怎么做
                """;

        InterviewPlan plan = service.buildPlan("字节跳动", "基础架构", "技术栈：Java、Redis、RAG", questions);

        assertNotNull(plan);
        assertEquals(8, plan.getItems().size());
        assertEquals("实习", plan.getItems().get(0).getCategory());
        assertEquals("项目", plan.getItems().get(2).getCategory());
        assertEquals("八股", plan.getItems().get(4).getCategory());
        assertEquals("AI/LLM", plan.getItems().get(6).getCategory());
        assertEquals("算法", plan.getItems().get(7).getCategory());
        assertTrue(plan.getSummary().contains("本场共 8 题"));
    }

    @Test
    void resolveCurrentQuestionOrder_shouldSupportNextQuestionAndExplicitReference() {
        String questions = """
                1. 介绍一下你的实习项目
                2. 这个项目难点是什么
                3. 讲讲 Redis 的淘汰策略
                """;
        InterviewPlan plan = service.buildPlan("通用", "技术", "", questions);

        assertEquals(1, service.resolveCurrentQuestionOrder(plan, 0, "我先回答一下"));
        assertEquals(2, service.resolveCurrentQuestionOrder(plan, 1, "我们换下一题吧"));
        assertEquals(3, service.resolveCurrentQuestionOrder(plan, 1, "我想回答第3题"));
    }
}
