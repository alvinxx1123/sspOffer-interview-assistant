package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ActivatedSkillSet {

    private final List<String> skillIds;
    private final List<String> toolScopes;
    private final List<String> permissions;
    private final List<String> reasons;
    private final String promptAddendum;

    public ActivatedSkillSet(List<String> skillIds, List<String> toolScopes,
                             List<String> permissions, List<String> reasons, String promptAddendum) {
        this.skillIds = copy(skillIds);
        this.toolScopes = copy(toolScopes);
        this.permissions = copy(permissions);
        this.reasons = copy(reasons);
        this.promptAddendum = promptAddendum != null ? promptAddendum : "";
    }

    public List<String> getSkillIds() {
        return skillIds;
    }

    public List<String> getToolScopes() {
        return toolScopes;
    }

    public List<String> getPermissions() {
        return permissions;
    }

    public List<String> getReasons() {
        return reasons;
    }

    public String getPromptAddendum() {
        return promptAddendum;
    }

    public String cacheKey() {
        return String.join("|", skillIds) + "::" + String.join("|", toolScopes)
                + "::" + String.join("|", permissions);
    }

    private static List<String> copy(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return Collections.unmodifiableList(new ArrayList<>(values));
    }
}
