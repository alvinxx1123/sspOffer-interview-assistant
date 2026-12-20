package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

public class AgentRubricCriterion {

    private String name;
    private int weight = 1;
    private List<String> keywords = new ArrayList<>();
    private List<String> anyOf = new ArrayList<>();

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public int getWeight() { return weight; }
    public void setWeight(int weight) { this.weight = weight; }
    public List<String> getKeywords() { return keywords; }
    public void setKeywords(List<String> keywords) { this.keywords = keywords != null ? keywords : new ArrayList<>(); }
    public List<String> getAnyOf() { return anyOf; }
    public void setAnyOf(List<String> anyOf) { this.anyOf = anyOf != null ? anyOf : new ArrayList<>(); }
}
