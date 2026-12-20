package com.interview.assistant.capability;

import com.interview.assistant.model.AgentToolResult;
import com.interview.assistant.model.RagRetrievedSnippet;
import com.interview.assistant.service.RagService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class InterviewSearchCapability {

    private final RagService ragService;

    public InterviewSearchCapability(RagService ragService) {
        this.ragService = ragService;
    }

    public AgentToolResult search(String query, String company, String department, int maxResults) {
        if (query == null || query.isBlank()) {
            query = (company != null ? company : "") + " " + (department != null ? department : "") + " 面试 面经";
        }
        String c = (company != null && !company.isBlank()) ? company.trim() : null;
        String d = (department != null && !department.isBlank()) ? department.trim() : null;
        List<RagRetrievedSnippet> results = ragService.searchWithCitations(query, c, d, maxResults);
        if (results.isEmpty()) {
            return AgentToolResult.error("interview_search", "未找到相关面经。可提醒用户先录入面经或换一个公司/部门再试。")
                    .putData("query", query)
                    .putData("company", c)
                    .putData("department", d);
        }
        AgentToolResult out = AgentToolResult.ok("interview_search", "已找到 " + results.size() + " 条相关面经片段。")
                .putData("query", query)
                .putData("company", c)
                .putData("department", d);
        for (int i = 0; i < results.size(); i++) {
            RagRetrievedSnippet snippet = results.get(i);
            String text = snippet.getText();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("rank", snippet.getRank());
            item.put("title", "面经片段 " + (i + 1));
            item.put("summary", text.length() > 600 ? text.substring(0, 600) + "..." : text);
            item.put("citationId", snippet.getCitationId());
            item.put("experienceId", snippet.getExperienceId());
            item.put("source", snippet.getSource());
            item.put("company", snippet.getCompany());
            item.put("department", snippet.getDepartment());
            item.put("type", snippet.getType());
            item.put("score", snippet.getScore());
            out.addItem(item);
        }
        return out;
    }
}
