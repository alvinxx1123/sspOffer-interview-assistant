package com.interview.assistant.service;

import com.interview.assistant.model.ActivatedSkillSet;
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
    private static final String RESUME_GROUNDING_SKILL = "resume-grounding-skill";
    private static final String INTERVIEW_EVALUATION_SKILL = "interview-evaluation-skill";
    private static final String EXPERIENCE_CLEANING_SKILL = "experience-cleaning-skill";
    private static final String HISTORY_COMPARISON_SKILL = "history-comparison-skill";
    private static final String ALGORITHM_PRACTICE_SKILL = "algorithm-practice-skill";
    private static final String CODE_EXECUTION_SKILL = "code-execution-skill";

    private final SkillPackService skillPackService;

    public SkillActivationService(SkillPackService skillPackService) {
        this.skillPackService = skillPackService;
    }

    public ActivatedSkillSet activateForTools(String userMessage) {
        String text = normalize(userMessage);
        LinkedHashSet<String> skillIds = new LinkedHashSet<>();
        LinkedHashSet<String> toolScopes = new LinkedHashSet<>();

        if (isInterviewSearch(text)) {
            activate(INTERVIEW_FLOW_SKILL, skillIds, toolScopes);
        }
        if (isResumeGrounding(text)) {
            activate(RESUME_GROUNDING_SKILL, skillIds, toolScopes);
        }
        if (isEvaluation(text)) {
            activate(INTERVIEW_EVALUATION_SKILL, skillIds, toolScopes);
        }
        if (isExperienceCleaning(text)) {
            activate(EXPERIENCE_CLEANING_SKILL, skillIds, toolScopes);
        }
        if (isHistoryComparison(text)) {
            activate(HISTORY_COMPARISON_SKILL, skillIds, toolScopes);
        }
        if (isAlgorithmPractice(text)) {
            activate(ALGORITHM_PRACTICE_SKILL, skillIds, toolScopes);
        }
        if (isCodeExecution(text)) {
            activate(CODE_EXECUTION_SKILL, skillIds, toolScopes);
        }

        if (toolScopes.isEmpty()) {
            activate(INTERVIEW_FLOW_SKILL, skillIds, toolScopes);
        }

        List<String> skills = new ArrayList<>(skillIds);
        return new ActivatedSkillSet(skills, new ArrayList<>(toolScopes), buildPromptAddendum(skills));
    }

    private void activate(String skillId,
                          LinkedHashSet<String> skillIds,
                          LinkedHashSet<String> toolScopes) {
        var manifest = skillPackService.getManifest(skillId);
        skillIds.add(manifest.getName());
        toolScopes.addAll(manifest.getToolScopes());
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

    private boolean isInterviewSearch(String text) {
        return containsAny(text, "面经", "面试", "八股", "高频", "考点", "公司", "部门", "岗位", "追问", "讲解");
    }

    private boolean isResumeGrounding(String text) {
        return containsAny(text, "简历", "实习", "项目", "经历", "技术栈", "候选人");
    }

    private boolean isEvaluation(String text) {
        return containsAny(text, "评分", "打分", "点评", "评价", "复盘", "改进建议", "不足", "亮点");
    }

    private boolean isExperienceCleaning(String text) {
        return containsAny(text, "清洗", "整理", "去重", "ocr", "录入", "噪音", "错别字");
    }

    private boolean isHistoryComparison(String text) {
        return containsAny(text, "历史", "对比", "进步", "退步", "趋势", "提升项", "退步项");
    }

    private boolean isAlgorithmPractice(String text) {
        return looksLikeQuestionId(text)
                || (text != null && text.matches(".*来道.*题.*"))
                || containsAny(text,
                "算法题", "力扣", "leetcode", "题库", "来道题", "一道题", "推荐题",
                "链表", "二叉树", "数组", "动态规划", "dp", "lru", "搜索插入", "反转链表",
                "两数之和", "在线 ide", "练习链接", "哪里练");
    }

    private boolean isCodeExecution(String text) {
        return text.matches("(?s)^(请|帮我|请帮我)?\\s*(运行|执行|编译|跑一下|run code).*")
                && !containsAny(text, "不要", "别运行", "不要执行", "只解释", "do not", "don't");
    }

    private boolean containsAny(String text, String... keywords) {
        if (text.isBlank()) return false;
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase().replaceAll("\\s+", " ");
    }

    private boolean looksLikeQuestionId(String text) {
        return text != null && text.matches(".*第\\s*\\d+\\s*题.*");
    }
}
