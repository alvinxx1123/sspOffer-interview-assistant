package com.interview.assistant.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class RagEvalReport {

    private LocalDateTime createdAt = LocalDateTime.now();
    private int totalCases;
    private int segmentCount;
    private List<RagEvalStrategyResult> strategyResults = new ArrayList<>();
    private List<RagEvalCaseResult> caseResults = new ArrayList<>();
    private List<String> failureReasons = new ArrayList<>();

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public int getTotalCases() { return totalCases; }
    public void setTotalCases(int totalCases) { this.totalCases = totalCases; }
    public int getSegmentCount() { return segmentCount; }
    public void setSegmentCount(int segmentCount) { this.segmentCount = segmentCount; }
    public List<RagEvalStrategyResult> getStrategyResults() { return strategyResults; }
    public void setStrategyResults(List<RagEvalStrategyResult> strategyResults) { this.strategyResults = strategyResults != null ? strategyResults : new ArrayList<>(); }
    public List<RagEvalCaseResult> getCaseResults() { return caseResults; }
    public void setCaseResults(List<RagEvalCaseResult> caseResults) { this.caseResults = caseResults != null ? caseResults : new ArrayList<>(); }
    public List<String> getFailureReasons() { return failureReasons; }
    public void setFailureReasons(List<String> failureReasons) { this.failureReasons = failureReasons != null ? failureReasons : new ArrayList<>(); }
}
