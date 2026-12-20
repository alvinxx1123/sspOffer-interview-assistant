package com.interview.assistant.service;

import com.interview.assistant.model.ActivatedSkillSet;
import com.interview.assistant.model.SkillManifest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

@Service
public class SkillActivationService {

    public static final String TOOL_SCOPE_INTERVIEW = "interview";
    public static final String TOOL_SCOPE_ALGORITHM = "algorithm";
    public static final String TOOL_SCOPE_CODE = "code";

    private static final String INTERVIEW_FLOW_SKILL = "interview-flow-skill";
    private static final String ALGORITHM_PRACTICE_SKILL = "algorithm-practice-skill";

    private final SkillPackService skillPackService;

    public SkillActivationService(SkillPackService skillPackService) {
        this.skillPackService = skillPackService;
    }

    public ActivatedSkillSet activateForTools(String userMessage) {
        String text = normalize(userMessage);
        LinkedHashSet<String> skillIds = new LinkedHashSet<>();
        LinkedHashSet<String> toolScopes = new LinkedHashSet<>();
        LinkedHashSet<String> permissions = new LinkedHashSet<>();
        List<String> reasons = new ArrayList<>();

        for (SkillManifest manifest : skillPackService.listManifests()) {
            String trigger = matchedTrigger(manifest, text);
            if (trigger != null) {
                activate(manifest, skillIds, toolScopes, permissions);
                reasons.add(manifest.getName() + ": trigger=" + trigger);
            }
        }
        if (looksLikeQuestionId(text)) {
            activate(skillPackService.getManifest(ALGORITHM_PRACTICE_SKILL), skillIds, toolScopes, permissions);
            reasons.add(ALGORITHM_PRACTICE_SKILL + ": question-id");
        }

        if (skillIds.isEmpty()) {
            activate(skillPackService.getManifest(INTERVIEW_FLOW_SKILL), skillIds, toolScopes, permissions);
            reasons.add(INTERVIEW_FLOW_SKILL + ": fallback");
        }

        List<String> skills = new ArrayList<>(skillIds);
        return new ActivatedSkillSet(skills, new ArrayList<>(toolScopes),
                new ArrayList<>(permissions), reasons, buildPromptAddendum(skills));
    }

    private String matchedTrigger(SkillManifest manifest, String text) {
        if (text.isBlank()) return null;
        for (String negative : manifest.getNegativeTriggers()) {
            if (!negative.isBlank() && text.contains(normalize(negative))) return null;
        }
        for (String trigger : manifest.getTriggers()) {
            if (!trigger.isBlank() && text.contains(normalize(trigger))) return trigger;
        }
        return null;
    }

    private void activate(SkillManifest manifest,
                          LinkedHashSet<String> skillIds,
                          LinkedHashSet<String> toolScopes,
                          LinkedHashSet<String> permissions) {
        skillIds.add(manifest.getName());
        toolScopes.addAll(manifest.getToolScopes());
        permissions.addAll(manifest.getPermissions());
    }

    private String buildPromptAddendum(Collection<String> skillIds) {
        StringBuilder sb = new StringBuilder();
        for (String skillId : skillIds) {
            String addendum = skillPackService.getPromptAddendum(skillId);
            if (addendum == null || addendum.isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append("\n\n");
            }
            sb.append("### ").append(skillId).append('\n').append(addendum.trim());
        }
        return sb.toString();
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase().replaceAll("\\s+", " ");
    }

    private boolean looksLikeQuestionId(String text) {
        return text != null && text.matches(".*第\\s*\\d+\\s*题.*");
    }
}
