package com.interview.assistant.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.capability.ResumeGroundingCapability;
import com.interview.assistant.model.InterviewPlan;
import com.interview.assistant.model.InterviewPlan.QuestionPlanItem;
import com.interview.assistant.model.InterviewState;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class InterviewPlanService {

    private static final Pattern QUESTION_PATTERN = Pattern.compile("(?m)^\\s*(\\d+)\\.\\s*(.+?)\\s*$");
    private static final Pattern QUESTION_REF_PATTERN = Pattern.compile("第\\s*(\\d+)\\s*题");

    private final ResumeGroundingCapability resumeGroundingCapability;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public InterviewPlanService(ResumeGroundingCapability resumeGroundingCapability) {
        this.resumeGroundingCapability = resumeGroundingCapability;
    }

    public InterviewPlan buildPlan(String company, String department, String resume, String questions) {
        String resumeProfile = resumeGroundingCapability.buildCandidateProfile(resume);
        return buildPlanWithProfile(company, department, resumeProfile, questions);
    }

    public InterviewPlan buildPlanWithProfile(String company, String department, String resumeProfile, String questions) {
        InterviewPlan plan = new InterviewPlan();
        plan.setCompany(blankToDefault(company, "通用"));
        plan.setDepartment(blankToDefault(department, "技术"));
        plan.setCandidateProfile(blankToDefault(resumeProfile, "暂无候选人画像。"));
        List<QuestionPlanItem> items = parseQuestions(questions);
        plan.setItems(items);
        plan.setSummary(buildSummary(items));
        return plan;
    }

    public String toJson(InterviewPlan plan) {
        try {
            return objectMapper.writeValueAsString(plan);
        } catch (JsonProcessingException e) {
            return "";
        }
    }

    public InterviewPlan fromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, InterviewPlan.class);
        } catch (Exception e) {
            return null;
        }
    }

    public String toStateJson(InterviewState state) {
        if (state == null) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(state);
        } catch (JsonProcessingException e) {
            return "";
        }
    }

    public InterviewState fromStateJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, InterviewState.class);
        } catch (Exception e) {
            return null;
        }
    }

    public int resolveCurrentQuestionOrder(InterviewPlan plan, Integer currentOrder, String userMessage) {
        if (plan == null || plan.getItems().isEmpty()) {
            return 0;
        }
        int fallback = (currentOrder != null && currentOrder > 0) ? Math.min(currentOrder, plan.getItems().size()) : 1;
        if (userMessage == null || userMessage.isBlank()) {
            return fallback;
        }
        int requested = explicitQuestionOrder(plan, userMessage);
        if (requested > 0) return requested;
        String normalized = userMessage.toLowerCase(Locale.ROOT);
        if (containsAny(normalized, "下一题", "换题", "切题", "下一个问题", "继续下一题")) {
            return Math.min(fallback + 1, plan.getItems().size());
        }
        int bestOrder = fallback;
        int bestScore = 0;
        for (QuestionPlanItem item : plan.getItems()) {
            int score = overlapScore(normalized, item.getQuestion());
            if (score > bestScore) {
                bestScore = score;
                bestOrder = item.getOrder();
            }
        }
        return bestScore >= 2 ? bestOrder : fallback;
    }

    public int explicitQuestionOrder(InterviewPlan plan, String userMessage) {
        if (plan == null || userMessage == null) return 0;
        Matcher matcher = QUESTION_REF_PATTERN.matcher(userMessage);
        if (!matcher.find()) return 0;
        try {
            int requested = Integer.parseInt(matcher.group(1));
            return requested >= 1 && requested <= plan.getItems().size() ? requested : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public String buildPlanPrompt(InterviewPlan plan, int currentOrder) {
        if (plan == null || plan.getItems().isEmpty()) {
            return "暂无结构化面试计划。";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("目标公司/部门：").append(blankToDefault(plan.getCompany(), "通用"))
                .append(" / ").append(blankToDefault(plan.getDepartment(), "技术")).append('\n');
        if (plan.getSummary() != null && !plan.getSummary().isBlank()) {
            sb.append("计划摘要：").append(plan.getSummary()).append('\n');
        }
        if (plan.getCandidateProfile() != null && !plan.getCandidateProfile().isBlank()) {
            sb.append("候选人画像：").append(plan.getCandidateProfile()).append('\n');
        }
        QuestionPlanItem current = findByOrder(plan, currentOrder);
        if (current != null) {
            sb.append('\n').append("当前主线题：第 ").append(current.getOrder()).append(" 题").append('\n');
            sb.append("题型：").append(current.getCategory()).append('\n');
            sb.append("问题：").append(current.getQuestion()).append('\n');
            sb.append("本题考察目标：").append(current.getObjective()).append('\n');
            if (!current.getExpectedSignals().isEmpty()) {
                sb.append("回答中应尽量命中的关键点：").append(String.join("；", current.getExpectedSignals())).append('\n');
            }
            if (!current.getFollowupDirections().isEmpty()) {
                sb.append("优先追问方向：").append(String.join("；", current.getFollowupDirections())).append('\n');
            }
        }
        sb.append('\n').append("整场题目主线：").append('\n');
        for (QuestionPlanItem item : plan.getItems()) {
            sb.append(item.getOrder()).append(". [").append(item.getCategory()).append("] ")
                    .append(item.getQuestion());
            if (item.getOrder() == currentOrder) {
                sb.append("  <- 当前围绕此题继续深挖");
            }
            sb.append('\n');
        }
        return sb.toString().trim();
    }

    private List<QuestionPlanItem> parseQuestions(String questions) {
        List<QuestionPlanItem> items = new ArrayList<>();
        if (questions == null || questions.isBlank()) {
            return items;
        }
        Matcher matcher = QUESTION_PATTERN.matcher(questions);
        List<String> rawQuestions = new ArrayList<>();
        while (matcher.find()) {
            rawQuestions.add(matcher.group(2).trim());
        }
        int total = rawQuestions.size();
        for (int i = 0; i < rawQuestions.size(); i++) {
            String question = rawQuestions.get(i);
            QuestionPlanItem item = new QuestionPlanItem();
            item.setOrder(i + 1);
            item.setQuestion(question);
            item.setCategory(inferCategory(i + 1, total, question));
            item.setObjective(inferObjective(item.getCategory(), question));
            item.setExpectedSignals(inferExpectedSignals(item.getCategory(), question));
            item.setFollowupDirections(inferFollowupDirections(item.getCategory(), question));
            items.add(item);
        }
        return items;
    }

    private String inferCategory(int order, int total, String question) {
        String q = normalize(question);
        if (containsAny(q, "算法", "复杂度", "链表", "数组", "二叉树", "回溯", "dp", "动态规划", "堆", "图", "lru", "双指针", "滑动窗口", "bfs", "dfs")) {
            return "算法";
        }
        if (containsAny(q, "llm", "rag", "agent", "transformer", "prompt", "微调", "大模型", "向量", "embedding")) {
            return "AI/LLM";
        }
        if (containsAny(q, "实习", "在公司", "当时负责", "线上", "落地", "产出")) {
            return "实习";
        }
        if (containsAny(q, "项目", "架构", "模块", "系统", "方案", "设计", "选型")) {
            return "项目";
        }
        if (containsAny(q, "hashmap", "concurrenthashmap", "redis", "mysql", "jvm", "spring", "线程池", "索引", "事务", "缓存", "锁", "tcp", "mq")) {
            return "八股";
        }
        if (order <= 2) {
            return "实习";
        }
        if (order <= Math.min(5, total)) {
            return "项目";
        }
        if (order >= total - 1) {
            return "AI/LLM";
        }
        return "八股";
    }

    private String inferObjective(String category, String question) {
        String q = normalize(question);
        if ("实习".equals(category)) {
            return containsAny(q, "难点", "挑战", "坑")
                    ? "验证经历真实性与问题解决能力，重点追问难点、取舍与结果。"
                    : "验证候选人在实习中的真实职责、投入深度与业务结果。";
        }
        if ("项目".equals(category)) {
            return containsAny(q, "为什么", "选型", "架构", "设计")
                    ? "考察项目设计、技术选型依据以及关键权衡。"
                    : "考察项目实现细节、性能优化与稳定性处理。";
        }
        if ("AI/LLM".equals(category)) {
            return "考察候选人是否真正理解 RAG/Agent/大模型相关原理，并能结合实战解释取舍。";
        }
        if ("算法".equals(category)) {
            return "考察候选人的抽象建模、复杂度分析与边界处理能力。";
        }
        return "考察后端基础知识是否扎实，以及是否能把原理落到具体场景。";
    }

    private List<String> inferExpectedSignals(String category, String question) {
        Set<String> signals = new LinkedHashSet<>();
        String q = normalize(question);
        if ("实习".equals(category) || "项目".equals(category)) {
            signals.add("先说明背景、目标和自己负责的部分");
            signals.add("说清关键实现细节而不是只讲结论");
            signals.add("补充数据指标、结果或线上效果");
        }
        if ("八股".equals(category)) {
            signals.add("原理说明准确");
            signals.add("能讲清适用场景和常见坑");
            signals.add("能结合项目落地举例");
        }
        if ("AI/LLM".equals(category)) {
            signals.add("能解释核心概念和链路");
            signals.add("能说出召回、生成、评估或成本权衡");
            signals.add("能结合自己的项目场景回答");
        }
        if ("算法".equals(category)) {
            signals.add("先说思路再写实现");
            signals.add("说明时间复杂度和空间复杂度");
            signals.add("补充边界情况");
        }
        if (containsAny(q, "为什么", "选型", "区别", "对比")) {
            signals.add("说明方案选择依据和替代方案比较");
        }
        return new ArrayList<>(signals);
    }

    private List<String> inferFollowupDirections(String category, String question) {
        Set<String> directions = new LinkedHashSet<>();
        directions.add("继续追问具体实现细节");
        directions.add("追问当时的权衡、异常场景和失败案例");
        if ("实习".equals(category) || "项目".equals(category)) {
            directions.add("追问数据指标、性能收益和落地效果");
        }
        if ("八股".equals(category)) {
            directions.add("追问原理如何映射到项目中的使用场景");
        }
        if ("AI/LLM".equals(category)) {
            directions.add("追问评估指标、召回质量和幻觉控制");
        }
        if ("算法".equals(category)) {
            directions.add("追问复杂度优化和边界 case");
        }
        if (containsAny(normalize(question), "并发", "高可用", "缓存", "数据库")) {
            directions.add("追问线上故障、容量上限与稳定性处理");
        }
        return new ArrayList<>(directions);
    }

    private String buildSummary(List<QuestionPlanItem> items) {
        if (items.isEmpty()) {
            return "暂无题目。";
        }
        int internship = countByCategory(items, "实习");
        int project = countByCategory(items, "项目");
        int bagu = countByCategory(items, "八股");
        int ai = countByCategory(items, "AI/LLM");
        int algorithm = countByCategory(items, "算法");
        return "本场共 " + items.size() + " 题，主线覆盖实习 " + internship + " 题、项目 " + project
                + " 题、八股 " + bagu + " 题、AI/LLM " + ai + " 题、算法 " + algorithm
                + " 题；现场追问时优先围绕当前题继续深挖，不随意跳题。";
    }

    private int countByCategory(List<QuestionPlanItem> items, String category) {
        int count = 0;
        for (QuestionPlanItem item : items) {
            if (category.equals(item.getCategory())) {
                count++;
            }
        }
        return count;
    }

    private QuestionPlanItem findByOrder(InterviewPlan plan, int order) {
        if (plan == null || order <= 0) {
            return null;
        }
        for (QuestionPlanItem item : plan.getItems()) {
            if (item.getOrder() == order) {
                return item;
            }
        }
        return null;
    }

    private int overlapScore(String userMessage, String question) {
        String normalizedMessage = normalize(userMessage);
        String normalizedQuestion = normalize(question);
        int score = 0;
        for (String token : normalizedQuestion.split("\\s+")) {
            if (token.length() < 2) {
                continue;
            }
            if (normalizedMessage.contains(token)) {
                score++;
            }
        }
        return score;
    }

    private boolean containsAny(String text, String... keywords) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String keyword : keywords) {
            if (text.contains(keyword.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{IsAlphabetic}\\p{IsDigit}\\p{IsIdeographic}]+", " ").trim();
    }

    private String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
