package com.interview.assistant.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.interview.assistant.entity.InterviewChatMessage;
import com.interview.assistant.entity.InterviewChatSession;
import com.interview.assistant.entity.InterviewTurn;
import com.interview.assistant.repository.InterviewChatMessageRepository;
import com.interview.assistant.repository.InterviewChatSessionRepository;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 会话结束后的后台报告与历史对比服务。
 */
@Service
public class InterviewCoachingService {

    private static final Logger log = LoggerFactory.getLogger(InterviewCoachingService.class);

    public static final String REPORT_PENDING = "PENDING";
    public static final String REPORT_GENERATING = "GENERATING";
    public static final String REPORT_COMPLETED = "COMPLETED";
    public static final String REPORT_FAILED = "FAILED";
    public static final String REPORT_INSUFFICIENT = "INSUFFICIENT";

    private final ChatLanguageModel coachModel;
    private final InterviewChatSessionRepository sessionRepository;
    private final InterviewChatMessageRepository messageRepository;
    private final SkillPackService skillPackService;
    private final InterviewScoringAgentService interviewScoringAgentService;
    private final InterviewTurnService interviewTurnService;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public InterviewCoachingService(@Qualifier("interviewChatModel") ChatLanguageModel coachModel,
                                   InterviewChatSessionRepository sessionRepository,
                                   InterviewChatMessageRepository messageRepository,
                                   SkillPackService skillPackService,
                                   InterviewScoringAgentService interviewScoringAgentService,
                                   InterviewTurnService interviewTurnService) {
        this.coachModel = coachModel;
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.skillPackService = skillPackService;
        this.interviewScoringAgentService = interviewScoringAgentService;
        this.interviewTurnService = interviewTurnService;
    }

    public interface ChineseRewriteAgent {
        @SystemMessage("""
            角色：你是中文面试点评整理助手。
            任务：把输入的面试评分 JSON 改写为全中文内容。
            要求：
            1. 只把 JSON 的值翻译/改写成自然中文，保留原有 JSON 键名和整体结构。
            2. summary、strengths、weaknesses、improvements、keyPointsMissing、studyTopics 的值必须全部是中文。
            3. 不要新增字段，不要删除字段，不要输出 markdown。
            4. 直接输出合法 JSON。
            """)
        @UserMessage("""
            请把下面这份面试评分结果改写为全中文 JSON，保留键名不变：

            {{json}}
            """)
        String rewrite(@V("json") String json);
    }

    public interface HistoryComparisonAdviceAgent {
        @SystemMessage("""
            角色：你是面试成长分析师。
            任务：根据本场完整面试评分结果与历史维度差值，输出中文 JSON，说明哪里进步、哪里退步、哪里稳定，以及优先加强建议。
            要求：只输出 JSON，不要 markdown，不要英文句子。
            输出格式：
            {
              "summary": "中文总结",
              "improvedAreas": ["..."],
              "weakerAreas": ["..."],
              "stableAreas": ["..."],
              "reinforcementSuggestions": ["..."]
            }
            """)
        @UserMessage("""
            本场评分结果：
            {{current_report}}

            历史对比维度差值：
            {{dimension_delta}}

            历史平均总分：{{history_mean}}
            本场总分：{{current_overall}}

            【历史对比补充规则】
            {{history_skill}}

            请按要求输出 JSON：
            """)
        String analyze(@V("current_report") String current_report,
                       @V("dimension_delta") String dimension_delta,
                       @V("history_mean") String history_mean,
                       @V("current_overall") String current_overall,
                       @V("history_skill") String history_skill);
    }

    private volatile ChineseRewriteAgent chineseRewriteAgent;
    private volatile HistoryComparisonAdviceAgent historyComparisonAdviceAgent;

    private ChineseRewriteAgent chineseRewriteAgent() {
        if (chineseRewriteAgent == null) {
            synchronized (this) {
                if (chineseRewriteAgent == null) {
                    chineseRewriteAgent = AiServices.builder(ChineseRewriteAgent.class).chatLanguageModel(coachModel).build();
                }
            }
        }
        return chineseRewriteAgent;
    }

    private HistoryComparisonAdviceAgent historyComparisonAdviceAgent() {
        if (historyComparisonAdviceAgent == null) {
            synchronized (this) {
                if (historyComparisonAdviceAgent == null) {
                    historyComparisonAdviceAgent = AiServices.builder(HistoryComparisonAdviceAgent.class)
                            .chatLanguageModel(coachModel)
                            .build();
                }
            }
        }
        return historyComparisonAdviceAgent;
    }

    /** 生成本场面试报告（结束后异步调用）：总评 + 历史对比（进步/退步数值化） */
    @Async
    public void generateSessionReportAsync(String sessionId) {
        sessionRepository.findBySessionId(sessionId).ifPresent(session -> {
            session.setReportStatus(REPORT_GENERATING);
            session.setReportError(null);
            sessionRepository.save(session);
        });
        try {
            generateSessionReport(sessionId);
        } catch (Exception e) {
            log.error("generateSessionReportAsync failed sessionId={}", sessionId, e);
            sessionRepository.findBySessionId(sessionId).ifPresent(session -> {
                session.setReportStatus(REPORT_FAILED);
                session.setReportError(e.getMessage() != null ? e.getMessage() : "报告生成失败");
                session.setReportSummary("报告生成失败，请检查模型配置或服务日志。");
                sessionRepository.save(session);
            });
        }
    }

    public void generateSessionReport(String sessionId) {
        InterviewChatSession s = sessionRepository.findBySessionId(sessionId).orElse(null);
        if (s == null) return;

        List<InterviewChatMessage> msgs = messageRepository.findBySession_IdOrderBySortOrderAscIdAsc(s.getId());
        List<InterviewTurn> turns = interviewTurnService != null
                ? interviewTurnService.list(sessionId) : List.of();
        String transcript = !turns.isEmpty()
                ? interviewTurnService.buildTranscript(turns)
                : (msgs != null ? buildSessionTranscript(msgs) : "");
        if (transcript.isBlank()) {
            s.setReportSummary("尚无有效作答，未生成评分。");
            s.setReportStatus(REPORT_INSUFFICIENT);
            s.setReportError(null);
            sessionRepository.save(s);
            return;
        }

        JsonNode eval = interviewScoringAgentService.evaluateSession(transcript, s.getResume());

        int overall = eval.path("overall").asInt(0);
        String summary = zh(eval.path("summary").asText(""));

        // 历史对比：取同公司同部门最近 20 场有 endedAt 的平均分
        List<InterviewChatSession> history;
        if (s.getCompany() != null && s.getDepartment() != null) {
            history = sessionRepository.findTop20ByCompanyAndDepartmentAndEndedAtNotNullOrderByEndedAtDesc(s.getCompany(), s.getDepartment());
        } else {
            history = sessionRepository.findTop20ByEndedAtNotNullOrderByEndedAtDesc();
        }
        int avg = 0;
        int n = 0;
        for (InterviewChatSession hs : history) {
            if (hs.getSessionId().equals(sessionId)) continue;
            if (hs.getOverallScore() != null) {
                avg += hs.getOverallScore();
                n++;
            }
        }
        int mean = n > 0 ? Math.round((float) avg / n) : overall;
        int delta = overall - mean;

        ObjectNode reportNode = normalizeEvaluationToChinese(eval);
        if (turns != null && !turns.isEmpty()) {
            reportNode.set("turns", objectMapper.valueToTree(turns));
        }
        reportNode.set("comparison", buildHistoryComparison(reportNode, history, sessionId, mean, delta, n));
        reportNode.set("nextPractice", buildNextPractice(reportNode));
        String reportJson = toJson(reportNode);

        s.setOverallScore(overall);
        s.setImprovementDelta(delta);
        s.setReportJson(reportJson);
        s.setReportSummary(summary);
        s.setReportStatus(REPORT_COMPLETED);
        s.setReportError(null);
        sessionRepository.save(s);
    }

    /** 兼容旧数据：若历史会话 reportJson 中缺少 comparison，则在读取时补齐并回写。 */
    public InterviewChatSession ensureComparisonInReport(InterviewChatSession session) {
        if (session == null || session.getSessionId() == null || session.getReportJson() == null || session.getReportJson().isBlank()) {
            return session;
        }
        JsonNode parsed = safeParseJson(session.getReportJson());
        if (!parsed.isObject()) return session;
        ObjectNode report = (ObjectNode) parsed;
        boolean changed = false;
        if (!report.has("nextPractice")) {
            report.set("nextPractice", buildNextPractice(report));
            changed = true;
        }
        if (report.has("comparison")) {
            if (changed) {
                session.setReportJson(toJson(report));
                sessionRepository.save(session);
            }
            return session;
        }

        List<InterviewChatSession> history;
        if (session.getCompany() != null && session.getDepartment() != null) {
            history = sessionRepository.findTop20ByCompanyAndDepartmentAndEndedAtNotNullOrderByEndedAtDesc(session.getCompany(), session.getDepartment());
        } else {
            history = sessionRepository.findTop20ByEndedAtNotNullOrderByEndedAtDesc();
        }

        int avg = 0;
        int n = 0;
        for (InterviewChatSession hs : history) {
            if (hs.getSessionId().equals(session.getSessionId())) continue;
            if (hs.getOverallScore() != null) {
                avg += hs.getOverallScore();
                n++;
            }
        }
        int mean = n > 0 ? Math.round((float) avg / n) : report.path("overall").asInt(0);
        int delta = report.path("overall").asInt(0) - mean;
        report.set("comparison", buildHistoryComparison(report, history, session.getSessionId(), mean, delta, n));
        report.set("nextPractice", buildNextPractice(report));
        changed = true;

        session.setReportJson(toJson(report));
        if ((session.getReportSummary() == null || session.getReportSummary().isBlank()) && report.has("summary")) {
            session.setReportSummary(report.path("summary").asText(""));
        }
        sessionRepository.save(session);
        return session;
    }

    private JsonNode safeParseJson(String s) {
        if (s == null) return objectMapper.createObjectNode();
        String text = s.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            text = text.substring(start, end + 1);
        }
        try {
            return objectMapper.readTree(text);
        } catch (Exception e) {
            return objectMapper.createObjectNode().put("overall", 0).put("summary", "解析失败").put("raw", s);
        }
    }

    /** 根据本场评分里暴露的补强主题，生成下一步可执行的练习建议。 */
    private ObjectNode buildNextPractice(JsonNode report) {
        ObjectNode next = objectMapper.createObjectNode();
        java.util.LinkedHashSet<String> topics = new java.util.LinkedHashSet<>();
        collectTopics(report.path("studyTopics"), topics);
        if (topics.isEmpty()) collectTopics(report.path("keyPointsMissing"), topics);
        if (topics.isEmpty()) collectTopics(report.path("weaknesses"), topics);
        if (topics.isEmpty()) topics.add("复盘本场回答");

        ArrayNode items = objectMapper.createArrayNode();
        int order = 1;
        for (String topic : topics) {
            if (items.size() >= 3) break;
            ObjectNode item = objectMapper.createObjectNode();
            item.put("order", order++);
            item.put("topic", topic);
            item.put("action", "围绕「" + topic + "」完成 1-2 道专项练习，并用“结论-原理-权衡-异常”四步复盘。");
            items.add(item);
        }
        next.put("summary", "建议优先补强：" + String.join("、", topics) + "。");
        next.set("items", items);
        return next;
    }

    private void collectTopics(JsonNode source, java.util.Set<String> topics) {
        if (source == null || !source.isArray()) return;
        for (JsonNode item : source) {
            String text = zh(item.asText(""));
            if (!text.isBlank()) topics.add(text);
            if (topics.size() >= 3) return;
        }
    }

    private String buildSessionTranscript(List<InterviewChatMessage> msgs) {
        StringBuilder sb = new StringBuilder();
        int round = 1;
        boolean hasUserAnswer = false;
        for (InterviewChatMessage msg : msgs) {
            if ("assistant".equals(msg.getRole())) {
                sb.append("第").append(round).append("轮面试官：").append(msg.getContent()).append("\n");
            } else if ("user".equals(msg.getRole())) {
                hasUserAnswer = true;
                sb.append("第").append(round).append("轮候选人：").append(msg.getContent()).append("\n\n");
                round++;
            }
        }
        return hasUserAnswer ? sb.toString().trim() : "";
    }

    private ObjectNode normalizeEvaluationToChinese(JsonNode eval) {
        if (eval instanceof ObjectNode objectNode) {
            return objectNode;
        }
        ObjectNode node = objectMapper.createObjectNode();
        if (eval != null && eval.isObject()) {
            node.setAll((ObjectNode) eval);
        }
        return node;
    }

    private ArrayNode toChineseArray(JsonNode source) {
        ArrayNode arr = objectMapper.createArrayNode();
        if (source != null && source.isArray()) {
            for (JsonNode item : source) {
                String text = zh(item.asText(""));
                if (!text.isBlank()) {
                    arr.add(text);
                }
            }
        }
        return arr;
    }

    private ObjectNode buildHistoryComparison(ObjectNode currentReport,
                                              List<InterviewChatSession> history,
                                              String currentSessionId,
                                              int meanOverall,
                                              int deltaOverall,
                                              int historyCount) {
        ObjectNode comparison = objectMapper.createObjectNode();
        comparison.put("historySampleSize", historyCount);
        if (historyCount == 0) {
            comparison.put("currentOverall", currentReport.path("overall").asInt(0));
            comparison.put("summary", "本场为能力基线，暂无可比较的历史成绩。");
            return comparison;
        }
        comparison.put("previousAverageOverall", meanOverall);
        comparison.put("currentOverall", currentReport.path("overall").asInt(0));
        comparison.put("overallDelta", deltaOverall);

        ObjectNode dimensionDelta = objectMapper.createObjectNode();
        ArrayNode improvedAreas = objectMapper.createArrayNode();
        ArrayNode weakerAreas = objectMapper.createArrayNode();
        ArrayNode stableAreas = objectMapper.createArrayNode();

        String[] keys = {"correctness", "depth", "structure", "communication", "risk"};
        String[] names = {"正确性", "技术深度", "回答结构", "表达沟通", "风险意识"};

        for (int i = 0; i < keys.length; i++) {
            Double avg = averageHistoricalDimension(history, currentSessionId, keys[i]);
            JsonNode dimension = currentReport.path("scores").path(keys[i]);
            if (avg == null || !dimension.isNumber()) continue;
            int current = dimension.asInt();
            double diff = roundOneDecimal(current - avg);
            dimensionDelta.put(keys[i], diff);
            if (diff >= 0.6) {
                improvedAreas.add(names[i] + "较历史平均提升 " + diff + " 分");
            } else if (diff <= -0.6) {
                weakerAreas.add(names[i] + "较历史平均下降 " + Math.abs(diff) + " 分");
            } else {
                stableAreas.add(names[i] + "与历史平均基本持平");
            }
        }

        comparison.set("dimensionDelta", dimensionDelta);

        JsonNode advice = buildHistoryAdvice(currentReport, dimensionDelta, meanOverall, deltaOverall);
        comparison.set("improvedAreas", preferChineseArray(advice.path("improvedAreas"), improvedAreas));
        comparison.set("weakerAreas", preferChineseArray(advice.path("weakerAreas"), weakerAreas));
        comparison.set("stableAreas", preferChineseArray(advice.path("stableAreas"), stableAreas));
        comparison.set("reinforcementSuggestions", preferChineseArray(advice.path("reinforcementSuggestions"), buildDefaultReinforcementSuggestions(weakerAreas)));
        comparison.put("summary", zh(advice.path("summary").asText(buildComparisonSummary(deltaOverall, improvedAreas, weakerAreas, historyCount))));
        return comparison;
    }

    private JsonNode buildHistoryAdvice(ObjectNode currentReport, ObjectNode dimensionDelta, int meanOverall, int deltaOverall) {
        try {
            String historySkill = skillPackService.getPromptAddendum("history-comparison-skill");
            ObjectNode adviceInput = currentReport.deepCopy();
            adviceInput.remove("turns");
            String json = historyComparisonAdviceAgent().analyze(
                    toJson(adviceInput),
                    toJson(dimensionDelta),
                    String.valueOf(meanOverall),
                    String.valueOf(currentReport.path("overall").asInt(0)),
                    historySkill
            );
            return safeParseJson(json);
        } catch (Exception e) {
            log.warn("生成历史对比建议失败，使用规则兜底", e);
            return objectMapper.createObjectNode().put("summary", buildComparisonSummary(deltaOverall, objectMapper.createArrayNode(), objectMapper.createArrayNode(), 0));
        }
    }

    private ArrayNode preferChineseArray(JsonNode candidate, ArrayNode fallback) {
        ArrayNode localized = toChineseArray(candidate);
        return localized.size() > 0 ? localized : toChineseArray(fallback);
    }

    private ArrayNode buildDefaultReinforcementSuggestions(ArrayNode weakerAreas) {
        ArrayNode suggestions = objectMapper.createArrayNode();
        if (weakerAreas != null) {
            for (JsonNode item : weakerAreas) {
                String text = zh(item.asText(""));
                if (text.contains("正确性")) {
                    suggestions.add("优先补齐核心知识点与关键结论，先确保回答准确，再展开细节。");
                } else if (text.contains("技术深度")) {
                    suggestions.add("补充底层原理、实现细节和方案权衡，避免只停留在概念层。");
                } else if (text.contains("回答结构")) {
                    suggestions.add("按背景、方案、结果、风险的顺序组织答案，让表达更完整。");
                } else if (text.contains("表达沟通")) {
                    suggestions.add("多做口头模拟面试，训练更清晰的表述与总结能力。");
                } else if (text.contains("风险意识")) {
                    suggestions.add("回答时主动补充异常场景、边界条件和降级兜底方案。");
                }
            }
        }
        if (suggestions.size() == 0) {
            suggestions.add("继续保持当前表现，并针对薄弱维度做专项训练。");
        }
        return suggestions;
    }

    private Double averageHistoricalDimension(List<InterviewChatSession> history, String currentSessionId, String key) {
        double sum = 0;
        int count = 0;
        for (InterviewChatSession session : history) {
            if (session == null || session.getSessionId() == null || session.getSessionId().equals(currentSessionId)) continue;
            JsonNode report = safeParseJson(session.getReportJson());
            JsonNode scores = report.path("scores");
            if (scores.has(key) && scores.get(key).isNumber()) {
                sum += scores.get(key).asDouble();
                count++;
            }
        }
        return count > 0 ? sum / count : null;
    }

    private double roundOneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private String buildComparisonSummary(int deltaOverall, ArrayNode improvedAreas, ArrayNode weakerAreas, int historyCount) {
        if (historyCount <= 0) {
            return "这是你的首场有效历史样本，后续完成更多模拟面试后可查看更稳定的历史对比结果。";
        }
        if (deltaOverall >= 5) {
            return "与历史表现相比，本场整体有明显进步，重点提升体现在：" + firstArea(improvedAreas) + "。";
        }
        if (deltaOverall <= -5) {
            return "与历史表现相比，本场整体有所回落，当前最需要补强的是：" + firstArea(weakerAreas) + "。";
        }
        if (improvedAreas.size() > 0 && weakerAreas.size() > 0) {
            return "本场整体与历史平均接近，部分维度有提升，但仍有短板需要继续打磨。";
        }
        return "本场整体与历史平均基本持平，建议继续保持并针对薄弱环节做专项训练。";
    }

    private String firstArea(ArrayNode array) {
        return array != null && array.size() > 0 ? array.get(0).asText("") : "核心表达与技术细节";
    }

    private String zh(String text) {
        if (text == null) return "";
        return text.trim()
                .replace("correctness", "正确性")
                .replace("depth", "技术深度")
                .replace("structure", "回答结构")
                .replace("communication", "表达沟通")
                .replace("risk", "风险意识")
                .replace("Correctness", "正确性")
                .replace("Depth", "技术深度")
                .replace("Structure", "回答结构")
                .replace("Communication", "表达沟通")
                .replace("Risk", "风险意识")
                .replace("Candidate", "候选人")
                .replace("candidate", "候选人")
                .replace("Detailed problem analysis", "问题分析比较细致")
                .replace("Clear explanation of optimization steps", "优化步骤说明较清晰")
                .replace("Good understanding of Kafka and thread pool management", "对 Kafka 与线程池管理理解较好")
                .replace("Effective use of monitoring and alerting", "体现了监控与告警意识")
                .replace("Could provide more context on the specific Kafka version and configuration used", "对具体 Kafka 版本和配置背景说明不足")
                .replace("Lack of mention of potential risks or trade-offs in optimizations", "较少提到优化方案的风险和权衡")
                .replace("Limited explanation of how the batch processing and caching optimizations were implemented", "对批处理和缓存优化的实现细节说明不足")
                .replace("No mention of error handling or fallback strategies", "没有提到错误处理或降级兜底策略")
                .replace("No discussion on how the optimizations were tested and validated", "没有说明优化结果如何测试和验证");
    }

    private String toJson(JsonNode node) {
        try {
            return objectMapper.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() <= max) return t;
        return t.substring(0, max) + "...";
    }
}
