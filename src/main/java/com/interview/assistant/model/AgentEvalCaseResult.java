package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

public class AgentEvalCaseResult {

    private String caseId;
    private String category;
    private String status;
    private List<String> toolRouting = new ArrayList<>();
    private List<String> structure = new ArrayList<>();
    private List<String> forbidden = new ArrayList<>();
    private Double semanticScore;
    private List<String> ragSnippets = new ArrayList<>();
    private List<String> failureReasons = new ArrayList<>();

    public AgentEvalCaseResult() {}

    public AgentEvalCaseResult(String caseId, String category) {
        this.caseId = caseId;
        this.category = category;
    }

    public String getCaseId() { return caseId; }
    public void setCaseId(String caseId) { this.caseId = caseId; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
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
}
