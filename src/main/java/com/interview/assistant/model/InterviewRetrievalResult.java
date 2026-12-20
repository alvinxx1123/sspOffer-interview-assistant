package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 检索子 Agent 的结构化输出。
 */
public class InterviewRetrievalResult {

    private String retrievalReason;
    private String focusedCategory;
    private List<String> snippets = new ArrayList<>();
    private List<RagRetrievedSnippet> citations = new ArrayList<>();

    public String getRetrievalReason() {
        return retrievalReason;
    }

    public void setRetrievalReason(String retrievalReason) {
        this.retrievalReason = retrievalReason;
    }

    public String getFocusedCategory() {
        return focusedCategory;
    }

    public void setFocusedCategory(String focusedCategory) {
        this.focusedCategory = focusedCategory;
    }

    public List<String> getSnippets() {
        return snippets;
    }

    public void setSnippets(List<String> snippets) {
        this.snippets = snippets != null ? snippets : new ArrayList<>();
    }

    public List<RagRetrievedSnippet> getCitations() {
        return citations;
    }

    public void setCitations(List<RagRetrievedSnippet> citations) {
        this.citations = citations != null ? citations : new ArrayList<>();
    }
}
