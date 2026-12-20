package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

public class SkillManifest {

    private String name;
    private String version;
    private String description;
    private List<String> examples = new ArrayList<>();
    private List<String> triggers = new ArrayList<>();
    private List<String> negativeTriggers = new ArrayList<>();
    private List<String> toolScopes = new ArrayList<>();
    private List<String> permissions = new ArrayList<>();
    private List<String> forbidden = new ArrayList<>();
    private List<String> evalCases = new ArrayList<>();

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public List<String> getExamples() { return examples; }
    public void setExamples(List<String> examples) { this.examples = copy(examples); }
    public List<String> getTriggers() { return triggers; }
    public void setTriggers(List<String> triggers) { this.triggers = copy(triggers); }
    public List<String> getNegativeTriggers() { return negativeTriggers; }
    public void setNegativeTriggers(List<String> negativeTriggers) { this.negativeTriggers = copy(negativeTriggers); }
    public List<String> getToolScopes() { return toolScopes; }
    public void setToolScopes(List<String> toolScopes) { this.toolScopes = copy(toolScopes); }
    public List<String> getPermissions() { return permissions; }
    public void setPermissions(List<String> permissions) { this.permissions = copy(permissions); }
    public List<String> getForbidden() { return forbidden; }
    public void setForbidden(List<String> forbidden) { this.forbidden = copy(forbidden); }
    public List<String> getEvalCases() { return evalCases; }
    public void setEvalCases(List<String> evalCases) { this.evalCases = copy(evalCases); }

    private List<String> copy(List<String> values) {
        return values != null ? new ArrayList<>(values) : new ArrayList<>();
    }
}
