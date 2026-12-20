package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class AgentEvalResult {

    private String name;
    private String status;
    private String message;
    private int sampleSize;
    private List<String> toolRouting = new ArrayList<>();
    private List<String> structure = new ArrayList<>();
    private List<String> forbidden = new ArrayList<>();
    private Double semanticScore;
    private List<String> ragSnippets = new ArrayList<>();
    private List<String> failureReasons = new ArrayList<>();
    private List<AgentEvalCaseResult> caseResults = new ArrayList<>();

    public AgentEvalResult() {}

    public AgentEvalResult(String name, String status, String message, int sampleSize) {
        this.name = name;
        this.status = status;
        this.message = message;
        this.sampleSize = sampleSize;
    }

    public static AgentEvalResult pass(String name, String message, int sampleSize) {
        return new AgentEvalResult(name, "pass", message, sampleSize);
    }

    public static AgentEvalResult fail(String name, String message, int sampleSize) {
        return new AgentEvalResult(name, "fail", message, sampleSize);
    }

    public static AgentEvalResult skipped(String name, String message) {
        return new AgentEvalResult(name, "skipped", message, 0);
    }

    public AgentEvalResult withCaseResults(List<AgentEvalCaseResult> caseResults) {
        this.caseResults = caseResults != null ? caseResults : new ArrayList<>();
        this.toolRouting = collectCaseValues("toolRouting");
        this.structure = collectCaseValues("structure");
        this.forbidden = collectCaseValues("forbidden");
        this.ragSnippets = collectCaseValues("ragSnippets");
        this.failureReasons = collectCaseValues("failureReasons");
        this.semanticScore = averageSemanticScore(this.caseResults);
        return this;
    }

    public AgentEvalResult withFailureReasons(List<String> failureReasons) {
        this.failureReasons = failureReasons != null ? failureReasons : new ArrayList<>();
        return this;
    }

    public AgentEvalResult withRagSnippets(List<String> ragSnippets) {
        this.ragSnippets = ragSnippets != null ? ragSnippets : new ArrayList<>();
        return this;
    }

    private List<String> collectCaseValues(String field) {
        Set<String> values = new LinkedHashSet<>();
        for (AgentEvalCaseResult result : caseResults) {
            List<String> source = switch (field) {
                case "toolRouting" -> result.getToolRouting();
                case "structure" -> result.getStructure();
                case "forbidden" -> result.getForbidden();
                case "ragSnippets" -> result.getRagSnippets();
                case "failureReasons" -> result.getFailureReasons();
                default -> List.of();
            };
            if (source != null) {
                values.addAll(source);
            }
            if (values.size() >= 20) {
                break;
            }
        }
        return values.stream().limit(20).toList();
    }

    private Double averageSemanticScore(List<AgentEvalCaseResult> results) {
        double sum = 0.0;
        int count = 0;
        for (AgentEvalCaseResult result : results) {
            if (result.getSemanticScore() != null) {
                sum += result.getSemanticScore();
                count++;
            }
        }
        if (count == 0) {
            return null;
        }
        return Math.round((sum / count) * 10.0) / 10.0;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public int getSampleSize() { return sampleSize; }
    public void setSampleSize(int sampleSize) { this.sampleSize = sampleSize; }
    public List<String> getToolRouting() { return toolRouting; }
    public void setToolRouting(List<String> toolRouting) { this.toolRouting = toolRouting != null ? toolRouting : new ArrayList<>(); }
    public List<String> getStructure() { return structure; }
    public void setStructure(List<String> structure) { this.structure = structure != null ? structure : new ArrayList<>(); }
    public List<String> getForbidden() { return forbidden; }
    public void setForbidden(List<String> forbidden) { this.forbidden = forbidden != null ? forbidden : new ArrayList<>(); }
    public Double getSemanticScore() { return semanticScore; }
    public void setSemanticScore(Double semanticScore) { this.semanticScore = semanticScore; }
    public List<String> getRagSnippets() { return ragSnippets; }
    public void setRagSnippets(List<String> ragSnippets) { this.ragSnippets = ragSnippets != null ? ragSnippets : new ArrayList<>(); }
    public List<String> getFailureReasons() { return failureReasons; }
    public void setFailureReasons(List<String> failureReasons) { this.failureReasons = failureReasons != null ? failureReasons : new ArrayList<>(); }
    public List<AgentEvalCaseResult> getCaseResults() { return caseResults; }
    public void setCaseResults(List<AgentEvalCaseResult> caseResults) { this.caseResults = caseResults != null ? caseResults : new ArrayList<>(); }
}
