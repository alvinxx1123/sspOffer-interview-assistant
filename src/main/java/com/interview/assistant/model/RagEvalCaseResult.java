package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

public class RagEvalCaseResult {

    private String caseId;
    private String strategy;
    private String query;
    private boolean hit;
    private int firstHitRank;
    private double groundedness;
    private List<String> expectedSnippets = new ArrayList<>();
    private List<String> hitExpectedSnippets = new ArrayList<>();
    private List<String> missingExpectedSnippets = new ArrayList<>();
    private List<RagRetrievedSnippet> retrieved = new ArrayList<>();
    private String failureReason;

    public String getCaseId() { return caseId; }
    public void setCaseId(String caseId) { this.caseId = caseId; }
    public String getStrategy() { return strategy; }
    public void setStrategy(String strategy) { this.strategy = strategy; }
    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    public boolean isHit() { return hit; }
    public void setHit(boolean hit) { this.hit = hit; }
    public int getFirstHitRank() { return firstHitRank; }
    public void setFirstHitRank(int firstHitRank) { this.firstHitRank = firstHitRank; }
    public double getGroundedness() { return groundedness; }
    public void setGroundedness(double groundedness) { this.groundedness = groundedness; }
    public List<String> getExpectedSnippets() { return expectedSnippets; }
    public void setExpectedSnippets(List<String> expectedSnippets) { this.expectedSnippets = expectedSnippets != null ? expectedSnippets : new ArrayList<>(); }
    public List<String> getHitExpectedSnippets() { return hitExpectedSnippets; }
    public void setHitExpectedSnippets(List<String> hitExpectedSnippets) { this.hitExpectedSnippets = hitExpectedSnippets != null ? hitExpectedSnippets : new ArrayList<>(); }
    public List<String> getMissingExpectedSnippets() { return missingExpectedSnippets; }
    public void setMissingExpectedSnippets(List<String> missingExpectedSnippets) { this.missingExpectedSnippets = missingExpectedSnippets != null ? missingExpectedSnippets : new ArrayList<>(); }
    public List<RagRetrievedSnippet> getRetrieved() { return retrieved; }
    public void setRetrieved(List<RagRetrievedSnippet> retrieved) { this.retrieved = retrieved != null ? retrieved : new ArrayList<>(); }
    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
}
