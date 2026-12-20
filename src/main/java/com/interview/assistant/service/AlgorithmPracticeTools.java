package com.interview.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.capability.AlgorithmCapability;
import com.interview.assistant.model.AgentToolResult;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

@Component
public class AlgorithmPracticeTools {

    private final AlgorithmCapability algorithmCapability;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AlgorithmPracticeTools(AlgorithmCapability algorithmCapability) {
        this.algorithmCapability = algorithmCapability;
    }

    @Tool("获取题库中的算法题列表。可选按难度筛选：easy / medium / hard。当用户要「一道算法题」「来道题」时调用；若未指定难度则从题库随机抽取一道并返回可跳转的本站在线 IDE 链接。")
    public String listAlgorithmQuestions(String difficulty) {
        return toJson(algorithmCapability.list(difficulty));
    }

    @Tool("根据题目标题或标题关键词查找一道算法题，返回结构化 JSON。若存在链接，链接位于 links 数组中。用户说「我要搜索插入位置」「给我反转链表」等具体题名时必须调用此工具。")
    public String findAlgorithmQuestionByTitle(String title) {
        return toJson(algorithmCapability.findByTitle(title));
    }

    @Tool("根据题目 ID 获取一道算法题的详情，返回结构化 JSON。仅当用户明确说「第几题」「ID 为 x 的题」时调用，否则优先用 findAlgorithmQuestionByTitle 按题名查找。")
    public String getAlgorithmQuestionById(long questionId) {
        return toJson(algorithmCapability.getById(questionId));
    }

    private String toJson(AgentToolResult result) {
        return result.toJson(objectMapper);
    }
}
