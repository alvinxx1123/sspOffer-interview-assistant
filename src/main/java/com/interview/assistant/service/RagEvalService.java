package com.interview.assistant.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.model.RagEvalCase;
import com.interview.assistant.model.RagEvalCaseResult;
import com.interview.assistant.model.RagEvalReport;
import com.interview.assistant.model.RagEvalStrategyResult;
import com.interview.assistant.model.RagRetrievedSnippet;
import com.interview.assistant.service.RagService.RetrievalStrategy;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * RAG 离线评测只负责选择测试集、调用统一检索入口和计算指标，不维护第二套检索实现。
 */
@Service
public class RagEvalService {

    private static final String EVAL_CASES_PATH = "rag-evals/retrieval-cases.json";
    private static final Map<String, RetrievalStrategy> STRATEGIES = new LinkedHashMap<>();

    static {
        STRATEGIES.put("bm25", RetrievalStrategy.BM25);
        STRATEGIES.put("vector", RetrievalStrategy.VECTOR);
        STRATEGIES.put("hybrid", RetrievalStrategy.HYBRID);
        STRATEGIES.put("reranker", RetrievalStrategy.RERANKER);
    }

    private final RagService ragService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RagEvalService(RagService ragService) {
        this.ragService = ragService;
    }

    public RagEvalReport runEval() {
        List<RagEvalCase> cases = loadEvalCases();
        RagEvalReport report = new RagEvalReport();
        report.setTotalCases(cases.size());
        report.setSegmentCount((int) ragService.indexSize());
        if (cases.size() != 50) {
            report.getFailureReasons().add("RAG eval cases 应为 50 条，当前 " + cases.size());
        }
        if (ragService.indexSize() == 0) {
            report.getFailureReasons().add("当前 RAG 索引没有 segment，无法判断召回错在哪里。");
        }

        List<RagEvalCaseResult> caseResults = new ArrayList<>();
        for (Map.Entry<String, RetrievalStrategy> strategy : STRATEGIES.entrySet()) {
            for (RagEvalCase evalCase : cases) {
                caseResults.add(evaluateCase(evalCase, strategy.getKey(), strategy.getValue()));
            }
        }
        report.setCaseResults(caseResults);
        report.setStrategyResults(summarizeStrategies(caseResults, cases.size()));
        return report;
    }

    public List<RagEvalCase> loadEvalCases() {
        ClassPathResource resource = new ClassPathResource(EVAL_CASES_PATH);
        if (!resource.exists()) {
            return List.of();
        }
        try (InputStream in = resource.getInputStream()) {
            return objectMapper.readValue(in, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private RagEvalCaseResult evaluateCase(RagEvalCase evalCase, String strategyName, RetrievalStrategy strategy) {
        int topK = evalCase.getTopK() > 0 ? evalCase.getTopK() : 5;
        List<RagRetrievedSnippet> retrieved = ragService.retrieve(
                evalCase.getQuery(), evalCase.getCompany(), evalCase.getDepartment(),
                topK, strategy, false);
        List<String> hitExpected = new ArrayList<>();
        List<String> missingExpected = new ArrayList<>();
        for (String expected : evalCase.getExpectedSnippets()) {
            if (containsExpected(retrieved, expected)) {
                hitExpected.add(expected);
            } else {
                missingExpected.add(expected);
            }
        }

        RagEvalCaseResult result = new RagEvalCaseResult();
        result.setCaseId(evalCase.getId());
        result.setStrategy(strategyName);
        result.setQuery(evalCase.getQuery());
        result.setExpectedSnippets(evalCase.getExpectedSnippets());
        result.setHitExpectedSnippets(hitExpected);
        result.setMissingExpectedSnippets(missingExpected);
        result.setRetrieved(retrieved);
        result.setGroundedness(groundedness(retrieved, evalCase.getExpectedSnippets()));
        int firstHitRank = firstHitRank(retrieved, evalCase.getExpectedSnippets());
        result.setFirstHitRank(firstHitRank);
        result.setHit(firstHitRank > 0);
        if (!result.isHit()) {
            result.setFailureReason(failureReason(evalCase, strategyName, retrieved));
        } else if (!missingExpected.isEmpty()) {
            result.setFailureReason("部分 expected snippets 未命中: " + missingExpected);
        }
        return result;
    }

    private List<RagEvalStrategyResult> summarizeStrategies(List<RagEvalCaseResult> caseResults, int totalCases) {
        List<RagEvalStrategyResult> summaries = new ArrayList<>();
        for (String strategy : STRATEGIES.keySet()) {
            List<RagEvalCaseResult> selected = caseResults.stream()
                    .filter(r -> strategy.equals(r.getStrategy()))
                    .toList();
            RagEvalStrategyResult summary = new RagEvalStrategyResult();
            summary.setStrategy(strategy);
            summary.setTotalCases(totalCases);
            int hitCases = (int) selected.stream().filter(RagEvalCaseResult::isHit).count();
            double hitAtK = round(totalCases == 0 ? 0.0 : (double) hitCases / (double) totalCases);
            summary.setHitCases(hitCases);
            summary.setHitAtK(hitAtK);
            summary.setRecallAtK(hitAtK);
            double reciprocalSum = selected.stream()
                    .filter(RagEvalCaseResult::isHit)
                    .mapToDouble(r -> 1.0 / r.getFirstHitRank())
                    .sum();
            summary.setMrr(round(totalCases == 0 ? 0.0 : reciprocalSum / (double) totalCases));
            double precision = selected.stream()
                    .mapToDouble(RagEvalCaseResult::getGroundedness)
                    .average()
                    .orElse(0.0);
            summary.setPrecisionAtK(round(precision));
            summary.setGroundedness(round(precision));
            int expectedTotal = selected.stream().mapToInt(r -> r.getExpectedSnippets().size()).sum();
            int expectedHit = selected.stream().mapToInt(r -> r.getHitExpectedSnippets().size()).sum();
            double evidenceRecall = round(expectedTotal == 0 ? 0.0 : (double) expectedHit / (double) expectedTotal);
            summary.setEvidenceRecallAtK(evidenceRecall);
            summary.setAverageHitSnippetRate(evidenceRecall);
            long completeCases = selected.stream()
                    .filter(r -> !r.getExpectedSnippets().isEmpty()
                            && r.getMissingExpectedSnippets().isEmpty())
                    .count();
            summary.setCompleteEvidenceRate(round(totalCases == 0 ? 0.0 : (double) completeCases / (double) totalCases));
            summary.setFailureReasons(selected.stream()
                    .filter(r -> r.getFailureReason() != null && !r.getFailureReason().isBlank())
                    .limit(10)
                    .map(r -> r.getCaseId() + ": " + r.getFailureReason())
                    .toList());
            summaries.add(summary);
        }
        return summaries;
    }

    private int firstHitRank(List<RagRetrievedSnippet> retrieved, List<String> expectedSnippets) {
        for (RagRetrievedSnippet snippet : retrieved) {
            for (String expected : expectedSnippets) {
                if (containsExpected(snippet.getText(), expected)) {
                    return snippet.getRank();
                }
            }
        }
        return 0;
    }

    private double groundedness(List<RagRetrievedSnippet> retrieved, List<String> expectedSnippets) {
        if (retrieved.isEmpty()) {
            return 0.0;
        }
        long grounded = retrieved.stream()
                .filter(snippet -> snippet.getCitationId() != null && !snippet.getCitationId().isBlank())
                .filter(snippet -> expectedSnippets.stream().anyMatch(expected -> containsExpected(snippet.getText(), expected)))
                .count();
        return round((double) grounded / (double) retrieved.size());
    }

    private boolean containsExpected(List<RagRetrievedSnippet> retrieved, String expected) {
        for (RagRetrievedSnippet snippet : retrieved) {
            if (containsExpected(snippet.getText(), expected)) {
                return true;
            }
        }
        return false;
    }

    private boolean containsExpected(String text, String expected) {
        return normalize(text).contains(normalize(expected));
    }

    private String failureReason(RagEvalCase evalCase, String strategy, List<RagRetrievedSnippet> retrieved) {
        if (retrieved.isEmpty()) {
            return strategy + " 没有返回候选，通常是向量阈值、BM25 分词或公司/部门过滤条件过紧。"
                    + " 查询: " + evalCase.getQuery();
        }
        return "未命中 expected snippets " + evalCase.getExpectedSnippets()
                + "；Top1=" + truncate(retrieved.get(0).getText(), 120);
    }

    private String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max) + "...";
    }

    private double round(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }
}
