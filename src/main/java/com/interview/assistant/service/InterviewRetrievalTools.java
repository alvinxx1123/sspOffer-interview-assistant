package com.interview.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.capability.InterviewInsightsCapability;
import com.interview.assistant.capability.InterviewSearchCapability;
import com.interview.assistant.model.AgentToolResult;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

@Component
public class InterviewRetrievalTools {

    private final InterviewSearchCapability interviewSearchCapability;
    private final InterviewInsightsCapability interviewInsightsCapability;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public InterviewRetrievalTools(InterviewSearchCapability interviewSearchCapability,
                                   InterviewInsightsCapability interviewInsightsCapability) {
        this.interviewSearchCapability = interviewSearchCapability;
        this.interviewInsightsCapability = interviewInsightsCapability;
    }

    @Tool("按公司或部门检索面经内容。当用户想查某公司/部门的面经、面试题、八股时调用。company 和 department 可为空表示不限定。")
    public String searchInterviews(String query, String company, String department) {
        return toJson(interviewSearchCapability.search(query, company, department, 5));
    }

    @Tool("生成面经高频考点统计。当用户问「这个公司高频考什么」「八股高频」时调用。company/department 可空。")
    public String interviewHotTopics(String company, String department) {
        return toJson(interviewInsightsCapability.hotTopics(company, department, 12));
    }

    private String toJson(AgentToolResult result) {
        return result.toJson(objectMapper);
    }
}
