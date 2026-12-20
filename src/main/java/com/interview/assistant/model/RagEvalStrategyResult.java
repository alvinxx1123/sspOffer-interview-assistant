package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

public class RagEvalStrategyResult {

    private String strategy;
    private int totalCases;
    private int hitCases;
    private double recallAtK;
    private double hitAtK;
    private double evidenceRecallAtK;
    private double precisionAtK;
    private double completeEvidenceRate;
    private double mrr;
    private double groundedness;
    private double averageHitSnippetRate;
    private List<String> failureReasons = new ArrayList<>();

    public String getStrategy() { return strategy; }
    public void setStrategy(String strategy) { this.strategy = strategy; }
    public int getTotalCases() { return totalCases; }
    public void setTotalCases(int totalCases) { this.totalCases = totalCases; }
    public int getHitCases() { return hitCases; }
    public void setHitCases(int hitCases) { this.hitCases = hitCases; }
    public double getRecallAtK() { return recallAtK; }
    public void setRecallAtK(double recallAtK) { this.recallAtK = recallAtK; }
    public double getHitAtK() { return hitAtK; }
    public void setHitAtK(double hitAtK) { this.hitAtK = hitAtK; }
    public double getEvidenceRecallAtK() { return evidenceRecallAtK; }
    public void setEvidenceRecallAtK(double evidenceRecallAtK) { this.evidenceRecallAtK = evidenceRecallAtK; }
    public double getPrecisionAtK() { return precisionAtK; }
    public void setPrecisionAtK(double precisionAtK) { this.precisionAtK = precisionAtK; }
    public double getCompleteEvidenceRate() { return completeEvidenceRate; }
    public void setCompleteEvidenceRate(double completeEvidenceRate) { this.completeEvidenceRate = completeEvidenceRate; }
    public double getMrr() { return mrr; }
    public void setMrr(double mrr) { this.mrr = mrr; }
    public double getGroundedness() { return groundedness; }
    public void setGroundedness(double groundedness) { this.groundedness = groundedness; }
    public double getAverageHitSnippetRate() { return averageHitSnippetRate; }
    public void setAverageHitSnippetRate(double averageHitSnippetRate) { this.averageHitSnippetRate = averageHitSnippetRate; }
    public List<String> getFailureReasons() { return failureReasons; }
    public void setFailureReasons(List<String> failureReasons) { this.failureReasons = failureReasons != null ? failureReasons : new ArrayList<>(); }
}
