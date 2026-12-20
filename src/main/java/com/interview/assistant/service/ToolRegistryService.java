package com.interview.assistant.service;

import com.interview.assistant.model.ToolSpec;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 单一工具目录：工具名称、工具范围、所需权限与风险等级。 */
@Service
public class ToolRegistryService {

    private static final List<ToolSpec> TOOLS = List.of(
            new ToolSpec("interview_search", "interview", "interview.experiences.read", false),
            new ToolSpec("interview_hot_topics", "interview", "interview.experiences.read", false),
            new ToolSpec("algorithm_list", "algorithm", "algorithm.questions.read", false),
            new ToolSpec("algorithm_find_by_title", "algorithm", "algorithm.questions.read", false),
            new ToolSpec("algorithm_get_by_id", "algorithm", "algorithm.questions.read", false),
            new ToolSpec("code_run", "code", "code.execute", true)
    );

    private final Map<String, List<ToolSpec>> byScope = TOOLS.stream()
            .collect(Collectors.groupingBy(ToolSpec::scope));

    public List<ToolSpec> list() {
        return TOOLS;
    }

    public List<ToolSpec> toolsFor(String scope) {
        return byScope.getOrDefault(scope, List.of());
    }

    public boolean canUseScope(String scope, Collection<String> permissions) {
        if (scope == null || permissions == null) return false;
        return byScope.getOrDefault(scope, List.of()).stream()
                .anyMatch(tool -> permissions.contains(tool.permission()));
    }

    public boolean requiresApproval(String toolName) {
        return TOOLS.stream().anyMatch(tool -> tool.name().equals(toolName) && tool.highRisk());
    }

    public Set<String> requiredPermissions(String scope) {
        return byScope.getOrDefault(scope, List.of()).stream()
                .map(ToolSpec::permission)
                .collect(Collectors.toSet());
    }
}
