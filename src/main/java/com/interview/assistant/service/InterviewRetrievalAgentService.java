package com.interview.assistant.service;

import com.interview.assistant.model.InterviewPlan;
import com.interview.assistant.model.InterviewPlan.QuestionPlanItem;
import com.interview.assistant.model.InterviewRetrievalResult;
import com.interview.assistant.model.RagRetrievedSnippet;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@Service
public class InterviewRetrievalAgentService {

    private final RagService ragService;

    public InterviewRetrievalAgentService(RagService ragService) {
        this.ragService = ragService;
    }

    public InterviewRetrievalResult retrieveForTurn(InterviewPlan plan,
                                                    int currentQuestionOrder,
                                                    String userMessage,
                                                    String company,
                                                    String department) {
        InterviewRetrievalResult result = new InterviewRetrievalResult();
        QuestionPlanItem current = findQuestion(plan, currentQuestionOrder);
        String focusedCategory = current != null ? current.getCategory() : "通用";
        result.setFocusedCategory(focusedCategory);

        String query = buildQuery(current, userMessage, company, department);
        List<RagRetrievedSnippet> citations = ragService.searchWithCitations(
                query,
                normalizeBlank(company),
                normalizeBlank(department),
                5
        );

        result.setCitations(citations);
        result.setSnippets(citations.stream()
                .map(snippet -> RagService.formatCitation(snippet, 500))
                .toList());
        result.setRetrievalReason(buildReason(current, userMessage, result.getSnippets().size()));
        return result;
    }

    public String formatForPrompt(InterviewRetrievalResult retrievalResult) {
        if (retrievalResult == null || retrievalResult.getSnippets().isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("\n\n【检索子 Agent 提供的相关面经参考】\n");
        if (retrievalResult.getFocusedCategory() != null && !retrievalResult.getFocusedCategory().isBlank()) {
            sb.append("关注题型：").append(retrievalResult.getFocusedCategory()).append('\n');
        }
        if (retrievalResult.getRetrievalReason() != null && !retrievalResult.getRetrievalReason().isBlank()) {
            sb.append("检索原因：").append(retrievalResult.getRetrievalReason()).append('\n');
        }
        sb.append(String.join("\n\n---\n\n", retrievalResult.getSnippets()));
        return sb.toString();
    }

    private String buildQuery(QuestionPlanItem current, String userMessage, String company, String department) {
        StringBuilder sb = new StringBuilder();
        if (company != null && !company.isBlank()) {
            sb.append(company).append(' ');
        }
        if (department != null && !department.isBlank()) {
            sb.append(department).append(' ');
        }
        if (current != null) {
            sb.append(current.getCategory()).append(' ');
            sb.append(current.getQuestion()).append(' ');
            if (current.getObjective() != null) {
                sb.append(current.getObjective()).append(' ');
            }
            if (current.getFollowupDirections() != null && !current.getFollowupDirections().isEmpty()) {
                sb.append(String.join(" ", current.getFollowupDirections())).append(' ');
            }
        }
        if (userMessage != null && !userMessage.isBlank()) {
            sb.append(userMessage);
        }
        return sb.toString().trim();
    }

    private String buildReason(QuestionPlanItem current, String userMessage, int hitCount) {
        StringBuilder sb = new StringBuilder();
        if (current != null) {
            sb.append("当前围绕第 ").append(current.getOrder()).append(" 题「").append(current.getCategory()).append("」继续深挖");
        } else {
            sb.append("当前按通用上下文检索");
        }
        if (userMessage != null && !userMessage.isBlank()) {
            sb.append("，并结合候选人刚才回答里的关键词补充召回");
        }
        sb.append("；命中 ").append(hitCount).append(" 条参考片段。");
        return sb.toString();
    }

    private QuestionPlanItem findQuestion(InterviewPlan plan, int currentQuestionOrder) {
        if (plan == null || currentQuestionOrder <= 0) {
            return null;
        }
        for (QuestionPlanItem item : plan.getItems()) {
            if (item.getOrder() == currentQuestionOrder) {
                return item;
            }
        }
        return null;
    }

    private String normalizeBlank(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
