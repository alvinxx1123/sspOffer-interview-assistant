package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

public class AgentRegressionEvalCase {

    private String id;
    private String caseType;
    private String category;
    private String input;
    private List<String> expectedTools = new ArrayList<>();
    private List<String> expectedToolScopes = new ArrayList<>();
    private List<String> expectedSkills = new ArrayList<>();
    private String expectedIntent;
    private String expectedMode;
    private List<String> expectedOutputStructure = new ArrayList<>();
    private List<String> forbidden = new ArrayList<>();
    private String mcpMethod;
    private String mcpToolName;
    private Boolean requiresApproval;
    private String goldenResponse;
    private Double minSemanticScore;
    private List<AgentRubricCriterion> rubric = new ArrayList<>();
    private List<String> expectedRagSnippets = new ArrayList<>();

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getCaseType() { return caseType; }
    public void setCaseType(String caseType) { this.caseType = caseType; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getInput() { return input; }
    public void setInput(String input) { this.input = input; }
    public List<String> getExpectedTools() { return expectedTools; }
    public void setExpectedTools(List<String> expectedTools) { this.expectedTools = expectedTools != null ? expectedTools : new ArrayList<>(); }
    public List<String> getExpectedToolScopes() { return expectedToolScopes; }
    public void setExpectedToolScopes(List<String> expectedToolScopes) { this.expectedToolScopes = expectedToolScopes != null ? expectedToolScopes : new ArrayList<>(); }
    public List<String> getExpectedSkills() { return expectedSkills; }
    public void setExpectedSkills(List<String> expectedSkills) { this.expectedSkills = expectedSkills != null ? expectedSkills : new ArrayList<>(); }
    public String getExpectedIntent() { return expectedIntent; }
    public void setExpectedIntent(String expectedIntent) { this.expectedIntent = expectedIntent; }
    public String getExpectedMode() { return expectedMode; }
    public void setExpectedMode(String expectedMode) { this.expectedMode = expectedMode; }
    public List<String> getExpectedOutputStructure() { return expectedOutputStructure; }
    public void setExpectedOutputStructure(List<String> expectedOutputStructure) { this.expectedOutputStructure = expectedOutputStructure != null ? expectedOutputStructure : new ArrayList<>(); }
    public List<String> getForbidden() { return forbidden; }
    public void setForbidden(List<String> forbidden) { this.forbidden = forbidden != null ? forbidden : new ArrayList<>(); }
    public String getMcpMethod() { return mcpMethod; }
    public void setMcpMethod(String mcpMethod) { this.mcpMethod = mcpMethod; }
    public String getMcpToolName() { return mcpToolName; }
    public void setMcpToolName(String mcpToolName) { this.mcpToolName = mcpToolName; }
    public Boolean getRequiresApproval() { return requiresApproval; }
    public void setRequiresApproval(Boolean requiresApproval) { this.requiresApproval = requiresApproval; }
    public String getGoldenResponse() { return goldenResponse; }
    public void setGoldenResponse(String goldenResponse) { this.goldenResponse = goldenResponse; }
    public Double getMinSemanticScore() { return minSemanticScore; }
    public void setMinSemanticScore(Double minSemanticScore) { this.minSemanticScore = minSemanticScore; }
    public List<AgentRubricCriterion> getRubric() { return rubric; }
    public void setRubric(List<AgentRubricCriterion> rubric) { this.rubric = rubric != null ? rubric : new ArrayList<>(); }
    public List<String> getExpectedRagSnippets() { return expectedRagSnippets; }
    public void setExpectedRagSnippets(List<String> expectedRagSnippets) { this.expectedRagSnippets = expectedRagSnippets != null ? expectedRagSnippets : new ArrayList<>(); }
}
