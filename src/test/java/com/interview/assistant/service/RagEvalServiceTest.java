package com.interview.assistant.service;

import com.interview.assistant.config.InterviewEmbeddingStore;
import com.interview.assistant.entity.InterviewExperience;
import com.interview.assistant.model.RagEvalReport;
import com.interview.assistant.model.RagEvalStrategyResult;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RagEvalServiceTest {

    private static final double MIN_RECALL_AT_K = 0.85;

    private RagService ragService;
    private RagEvalService ragEvalService;

    @BeforeEach
    void setUp() {
        AllMiniLmL6V2EmbeddingModel embeddingModel = new AllMiniLmL6V2EmbeddingModel();
        InterviewEmbeddingStore store = new InterviewEmbeddingStore();
        ragService = new RagService(embeddingModel, store);
        ragEvalService = new RagEvalService(ragService);
        ragService.indexExperiences(sampleExperiences());
    }

    @Test
    void shouldMeetRagRecallGateForEveryStrategy() {
        RagEvalReport report = ragEvalService.runEval();
        System.out.println("[RAG EVAL SUMMARY] threshold=%.3f strategies=%s".formatted(
                MIN_RECALL_AT_K,
                report.getStrategyResults().stream()
                        .map(result -> "%s hit@k=%.3f evidenceRecall=%.3f precision=%.3f mrr=%.3f complete=%.3f"
                                .formatted(result.getStrategy(), result.getHitAtK(),
                                        result.getEvidenceRecallAtK(), result.getPrecisionAtK(),
                                        result.getMrr(), result.getCompleteEvidenceRate()))
                        .toList()
        ));

        assertEquals(50, report.getTotalCases());
        assertEquals(4, report.getStrategyResults().size());
        assertEquals(200, report.getCaseResults().size());
        assertTrue(report.getSegmentCount() > 0);
        assertTrue(report.getFailureReasons().isEmpty(), report.getFailureReasons().toString());
        for (RagEvalStrategyResult result : report.getStrategyResults()) {
            assertEquals(50, result.getTotalCases());
            assertTrue(result.getMrr() >= 0.0 && result.getMrr() <= 1.0);
            assertTrue(result.getGroundedness() >= 0.0 && result.getGroundedness() <= 1.0);
            assertTrue(result.getHitAtK() >= MIN_RECALL_AT_K,
                    "%s hit@k %.3f < %.3f: %s".formatted(
                            result.getStrategy(), result.getHitAtK(), MIN_RECALL_AT_K, result.getFailureReasons()));
            assertEquals(result.getHitAtK(), result.getRecallAtK(),
                    "recallAtK 仅为兼容字段，语义等同于 Hit@K");
            assertTrue(result.getEvidenceRecallAtK() >= 0.0 && result.getEvidenceRecallAtK() <= 1.0);
            assertTrue(result.getPrecisionAtK() >= 0.0 && result.getPrecisionAtK() <= 1.0);
            assertTrue(result.getCompleteEvidenceRate() >= 0.0 && result.getCompleteEvidenceRate() <= 1.0);
        }
        assertTrue(report.getStrategyResults().stream().anyMatch(result -> result.getGroundedness() > 0.0));
        assertTrue(report.getCaseResults().stream()
                .flatMap(result -> result.getRetrieved().stream())
                .allMatch(snippet -> snippet.getCitationId() != null && !snippet.getCitationId().isBlank()));
        assertFalse(report.getCaseResults().stream()
                .filter(r -> "bm25".equals(r.getStrategy()) && r.isHit())
                .findFirst()
                .orElseThrow()
                .getRetrieved()
                .isEmpty());

        var evalCase = ragEvalService.loadEvalCases().get(0);
        var direct = ragService.retrieve(evalCase.getQuery(), evalCase.getCompany(), evalCase.getDepartment(),
                evalCase.getTopK(), RagService.RetrievalStrategy.RERANKER, false);
        var evaluated = report.getCaseResults().stream()
                .filter(r -> "reranker".equals(r.getStrategy()) && evalCase.getId().equals(r.getCaseId()))
                .findFirst()
                .orElseThrow();
        assertEquals(
                direct.stream().map(snippet -> snippet.getCitationId()).toList(),
                evaluated.getRetrieved().stream().map(snippet -> snippet.getCitationId()).toList(),
                "线上检索与 RAG 评测必须使用同一路径和同一顺序");
    }

    private List<InterviewExperience> sampleExperiences() {
        return List.of(
                experience(1L, "牛客", "字节跳动", "后端", "校招", "基础架构部",
                        "一面问了项目，Redis缓存设计，MySQL索引优化。二面算法题：两数之和、LRU缓存。三面系统设计：设计短链服务。",
                        "KV 存储引擎，RocksDB compaction 策略、LSM 读放大优化。",
                        "微服务项目，使用Spring Cloud，Redis缓存热点数据",
                        "Redis持久化、MySQL事务隔离级别、JVM内存模型",
                        "Transformer结构、RAG原理、大模型微调方法",
                        "两数之和、LRU缓存、反转链表"),
                experience(2L, "牛客", "阿里巴巴", "Java开发", "校招", "淘宝",
                        "项目深挖，问了很多细节。算法：手写单例、生产者消费者。八股：HashMap、ConcurrentHashMap、线程池。",
                        null,
                        "电商秒杀系统设计",
                        "HashMap原理、线程池参数、锁优化",
                        null,
                        "手写单例、生产者消费者"),
                experience(3L, "小红书", "腾讯", "后端", "实习", "WXG",
                        "一面基础+算法，二面项目，三面HR。算法：二叉树遍历、链表相交。问了很多Go和Java的区别。",
                        null,
                        "高并发系统开发",
                        "Go协程、Java多线程对比、Redis集群",
                        null,
                        "二叉树中序遍历、链表相交"),
                experience(4L, "牛客", "美团", "后端", "校招", "到家",
                        "项目问得很细，问到了具体的技术选型原因。算法：快速排序、二分查找变种。八股：Kafka、分布式事务。",
                        null,
                        "消息队列系统",
                        "Kafka原理、分布式事务、限流熔断",
                        null,
                        "快速排序、二分查找"),
                experience(5L, "牛客", "字节跳动", "后端", "校招", "基础架构部",
                        "二面项目深挖：大模型 RAG 检索项目和 Redis 项目。八股包含 Java、缓存与分布式。",
                        null,
                        "大模型 RAG 检索项目，使用 LangChain；Redis 项目：持久化 RDB/AOF、集群模式。",
                        "HashMap、ConcurrentHashMap、线程池、TCP；Redis 和 Memcached 区别、CAP、Raft。",
                        null,
                        "链表双指针 mid 题")
        );
    }

    private InterviewExperience experience(Long id,
                                           String source,
                                           String company,
                                           String position,
                                           String type,
                                           String department,
                                           String content,
                                           String internship,
                                           String project,
                                           String bagu,
                                           String llm,
                                           String algo) {
        InterviewExperience e = new InterviewExperience();
        e.setId(id);
        e.setSource(source);
        e.setCompany(company);
        e.setPosition(position);
        e.setType(type);
        e.setDepartment(department);
        e.setContent(content);
        e.setInternshipExperiences(internship);
        e.setProjectExperience(project);
        e.setBaguQuestions(bagu);
        e.setLlmQuestions(llm);
        e.setAlgorithmQuestions(algo);
        return e;
    }
}
