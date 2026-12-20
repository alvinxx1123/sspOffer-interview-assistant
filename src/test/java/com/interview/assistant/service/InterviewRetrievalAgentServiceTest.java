package com.interview.assistant.service;

import com.interview.assistant.config.InterviewEmbeddingStore;
import com.interview.assistant.entity.InterviewExperience;
import com.interview.assistant.model.InterviewPlan;
import com.interview.assistant.model.InterviewRetrievalResult;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InterviewRetrievalAgentServiceTest {

    private InterviewRetrievalAgentService retrievalAgentService;
    private InterviewPlanService planService;

    @BeforeEach
    void setUp() {
        RagService ragService = new RagService(new AllMiniLmL6V2EmbeddingModel(), new InterviewEmbeddingStore());
        InterviewExperience exp = new InterviewExperience();
        exp.setId(1L);
        exp.setCompany("字节跳动");
        exp.setDepartment("基础架构");
        exp.setPosition("后端");
        exp.setSource("牛客");
        exp.setContent("一面项目深挖，追问 Redis 缓存一致性与高并发。");
        exp.setProjectExperiences("项目里用了 Redis、MySQL 和 MQ，重点问缓存一致性、降级和高并发。");
        exp.setBaguQuestions("Redis 缓存击穿、穿透、雪崩；MySQL 索引；线程池。");
        ragService.indexExperience(exp);

        retrievalAgentService = new InterviewRetrievalAgentService(ragService);
        planService = new InterviewPlanService(new com.interview.assistant.capability.ResumeGroundingCapability());
    }

    @Test
    void shouldRetrieveContextBasedOnCurrentQuestion() {
        InterviewPlan plan = planService.buildPlan("字节跳动", "基础架构", "", """
                1. 介绍你的项目
                2. 你项目里 Redis 缓存一致性是怎么做的
                """);
        InterviewRetrievalResult result = retrievalAgentService.retrieveForTurn(
                plan,
                2,
                "我主要用了延迟双删，但高并发下还有竞态",
                "字节跳动",
                "基础架构"
        );

        assertNotNull(result);
        assertTrue("项目".equals(result.getFocusedCategory()) || "八股".equals(result.getFocusedCategory()));
        assertFalse(result.getSnippets().isEmpty());
        assertFalse(result.getCitations().isEmpty());
        assertTrue(result.getCitations().stream().allMatch(citation -> citation.getCitationId().startsWith("rag-")));
        assertTrue(retrievalAgentService.formatForPrompt(result).contains("[rag-"));
        assertTrue(result.getRetrievalReason().contains("第 2 题"));
    }
}
