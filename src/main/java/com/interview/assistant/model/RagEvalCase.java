package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

public class RagEvalCase {

    private String id;
    private String query;
    private String company;
    private String department;
    private int topK = 5;
    private List<String> expectedSnippets = new ArrayList<>();
    private String note;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    public String getCompany() { return company; }
    public void setCompany(String company) { this.company = company; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public int getTopK() { return topK; }
    public void setTopK(int topK) { this.topK = topK; }
    public List<String> getExpectedSnippets() { return expectedSnippets; }
    public void setExpectedSnippets(List<String> expectedSnippets) { this.expectedSnippets = expectedSnippets != null ? expectedSnippets : new ArrayList<>(); }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
