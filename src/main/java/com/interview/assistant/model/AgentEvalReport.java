package com.interview.assistant.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class AgentEvalReport {

    private LocalDateTime createdAt = LocalDateTime.now();
    private int total;
    private int passed;
    private int failed;
    private int skipped;
    private int notRun;
    private List<AgentEvalResult> results = new ArrayList<>();

    public AgentEvalReport() {}

    public AgentEvalReport(List<AgentEvalResult> results) {
        this.results = results != null ? results : new ArrayList<>();
        this.total = this.results.size();
        for (AgentEvalResult result : this.results) {
            if ("pass".equals(result.getStatus())) passed++;
            else if ("fail".equals(result.getStatus())) failed++;
            else if ("not_run".equals(result.getStatus())) notRun++;
            else skipped++;
        }
    }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public int getTotal() { return total; }
    public void setTotal(int total) { this.total = total; }
    public int getPassed() { return passed; }
    public void setPassed(int passed) { this.passed = passed; }
    public int getFailed() { return failed; }
    public void setFailed(int failed) { this.failed = failed; }
    public int getNotRun() { return notRun; }
    public int getSkipped() { return skipped; }
    public void setSkipped(int skipped) { this.skipped = skipped; }
    public List<AgentEvalResult> getResults() { return results; }
    public void setResults(List<AgentEvalResult> results) { this.results = results; }
}
