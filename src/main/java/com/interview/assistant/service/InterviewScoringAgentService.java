package com.interview.assistant.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.interview.assistant.model.InterviewTurnAssessment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class InterviewScoringAgentService {

    private static final Logger log = LoggerFactory.getLogger(InterviewScoringAgentService.class);

    private final ChatLanguageModel coachModel;
    private final RagService ragService;
    private final SkillPackService skillPackService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public InterviewScoringAgentService(@Qualifier("interviewChatModel") ChatLanguageModel coachModel,
                                        RagService ragService,
                                        SkillPackService skillPackService) {
        this.coachModel = coachModel;
        this.ragService = ragService;
        this.skillPackService = skillPackService;
    }

    public interface EvaluationAgent {
        @SystemMessage("""
            角色：你是面试教练，负责对候选人的回答打分并给建议。
            任务：对主观/场景题回答进行维度评分，并给出改进建议、短板与补强方向。
            语言要求：所有内容必须使用中文。JSON 的键名保持英文，但 summary、strengths、weaknesses、improvements、keyPointsMissing、studyTopics 的值必须全部是中文，禁止输出英文句子。
            输出：严格输出 JSON（不要 markdown），字段如下：
            {
              "scores": {
                "correctness": 0-5,
                "depth": 0-5,
                "structure": 0-5,
                "communication": 0-5,
                "risk": 0-5
              },
              "overall": 0-100,
              "strengths": ["..."],
              "weaknesses": ["..."],
              "improvements": ["..."],
              "keyPointsMissing": ["..."],
              "studyTopics": ["..."],
              "summary": "一句话总结"
            }
            评分准则：60 分=覆盖部分关键点但偏浅；100 分=关键点全、理解深、有权衡、有落地。
            """)
        @UserMessage("""
            题目：{{question}}

            候选人回答：
            {{answer}}

            候选人简历要点：
            {{resume}}

            相关面经参考（可能为空）：
            {{rag}}

            【评分补充规则】
            {{evaluation_skill}}

            请按要求输出 JSON：
            """)
        String evaluate(@V("question") String question, @V("answer") String answer, @V("resume") String resume, @V("rag") String rag,
                        @V("evaluation_skill") String evaluation_skill);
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

    private volatile EvaluationAgent evaluationAgent;
    private volatile ChineseRewriteAgent chineseRewriteAgent;

    private EvaluationAgent evaluationAgent() {
        if (evaluationAgent == null) {
            synchronized (this) {
                if (evaluationAgent == null) {
                    evaluationAgent = AiServices.builder(EvaluationAgent.class).chatLanguageModel(coachModel).build();
                }
            }
        }
        return evaluationAgent;
    }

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

    public JsonNode evaluateAnswer(String question, String answer, String resume, String company, String department) {
        return evaluate(question, truncate(answer, 2000), resume, buildRag(question + " " + answer, company, department));
    }

    public JsonNode evaluateSession(String transcript, String resume) {
        if (transcript.length() > 24_000) {
            throw new IllegalArgumentException("会话内容超出本次报告预算，无法生成完整评分。");
        }
        return evaluate("根据实际问答顺序评估整场模拟面试。", transcript, resume, "");
    }

    private JsonNode evaluate(String question, String answer, String resume, String rag) {
        String evaluationSkill = skillPackService.getPromptAddendum("interview-evaluation-skill");
        JsonNode parsed = safeParseJson(evaluationAgent().evaluate(question, answer,
                truncate(resume, 1500), rag, evaluationSkill));
        if (parsed == null || !parsed.path("overall").isIntegralNumber()
                || parsed.path("overall").asInt() < 0 || parsed.path("overall").asInt() > 100) {
            throw new IllegalStateException("模型未返回有效的评分，请重试。");
        }
        return normalizeEvaluationToChinese(parsed);
    }

    public InterviewTurnAssessment buildTurnAssessment(String question, String answer, String resume, String company, String department) {
        JsonNode evaluation = evaluateAnswer(question, answer, resume, company, department);
        InterviewTurnAssessment assessment = new InterviewTurnAssessment();
        int overall = evaluation.path("overall").asInt(0);
        assessment.setOverallSignal(overall >= 75 ? "strong" : overall >= 55 ? "medium" : "weak");
        assessment.setMissingPoints(toList(evaluation.path("keyPointsMissing")));

        List<String> followupFocus = new ArrayList<>();
        followupFocus.addAll(toList(evaluation.path("weaknesses")));
        if (followupFocus.isEmpty()) {
            followupFocus.addAll(toList(evaluation.path("improvements")));
        }
        assessment.setRecommendedFollowupFocus(trimList(followupFocus, 3));
        assessment.setCanAdvance(overall >= 72 || assessment.getMissingPoints().isEmpty());
        return assessment;
    }

    private List<String> trimList(List<String> input, int max) {
        if (input.size() <= max) {
            return input;
        }
        return new ArrayList<>(input.subList(0, max));
    }

    private List<String> toList(JsonNode array) {
        List<String> result = new ArrayList<>();
        if (array != null && array.isArray()) {
            for (JsonNode item : array) {
                String text = item.asText("");
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    private String buildRag(String query, String company, String department) {
        String c = (company != null && !company.isBlank()) ? company.trim() : null;
        String d = (department != null && !department.isBlank()) ? department.trim() : null;
        List<String> relevant = ragService.search(query, c, d, 5);
        if (relevant.isEmpty()) return "";
        return String.join("\n\n---\n\n", relevant.stream().map(t -> t.length() > 500 ? t.substring(0, 500) + "..." : t).toList());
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
            return null;
        }
    }

    private ObjectNode normalizeEvaluationToChinese(JsonNode eval) {
        JsonNode localized = localizeEvaluationIfNeeded(eval);
        ObjectNode node = objectMapper.createObjectNode();
        JsonNode scores = localized.path("scores");
        ObjectNode scoreNode = objectMapper.createObjectNode();
        scoreNode.put("correctness", scores.path("correctness").asInt(0));
        scoreNode.put("depth", scores.path("depth").asInt(0));
        scoreNode.put("structure", scores.path("structure").asInt(0));
        scoreNode.put("communication", scores.path("communication").asInt(0));
        scoreNode.put("risk", scores.path("risk").asInt(0));
        node.set("scores", scoreNode);
        node.put("overall", localized.path("overall").asInt(0));
        node.set("strengths", toChineseArray(localized.path("strengths")));
        node.set("weaknesses", toChineseArray(localized.path("weaknesses")));
        node.set("improvements", toChineseArray(localized.path("improvements")));
        node.set("keyPointsMissing", toChineseArray(localized.path("keyPointsMissing")));
        node.set("studyTopics", toChineseArray(localized.path("studyTopics")));
        node.put("summary", zh(localized.path("summary").asText("")));
        return node;
    }

    private JsonNode localizeEvaluationIfNeeded(JsonNode eval) {
        if (eval == null || !eval.isObject()) return objectMapper.createObjectNode();
        if (!containsEnglishNarrative(eval)) {
            return eval;
        }
        try {
            String rewritten = chineseRewriteAgent().rewrite(toJson(eval));
            JsonNode parsed = safeParseJson(rewritten);
            if (parsed != null && parsed.isObject() && eval.path("overall").equals(parsed.path("overall"))
                    && eval.path("scores").equals(parsed.path("scores"))) {
                return parsed;
            }
        } catch (Exception e) {
            log.warn("中文化评分结果失败，继续使用原始结果", e);
        }
        return eval;
    }

    private boolean containsEnglishNarrative(JsonNode eval) {
        return hasEnglish(eval.path("summary").asText(""))
                || arrayContainsEnglish(eval.path("strengths"))
                || arrayContainsEnglish(eval.path("weaknesses"))
                || arrayContainsEnglish(eval.path("improvements"))
                || arrayContainsEnglish(eval.path("keyPointsMissing"))
                || arrayContainsEnglish(eval.path("studyTopics"));
    }

    private boolean arrayContainsEnglish(JsonNode array) {
        if (array == null || !array.isArray()) return false;
        for (JsonNode item : array) {
            if (hasEnglish(item.asText(""))) return true;
        }
        return false;
    }

    private boolean hasEnglish(String text) {
        return text != null && text.matches("(?s).*\\b[A-Za-z]+(?:\\s+[A-Za-z]+){4,}\\b.*");
    }

    private ArrayNode toChineseArray(JsonNode source) {
        ArrayNode arr = objectMapper.createArrayNode();
        if (source != null && source.isArray()) {
            for (JsonNode item : source) {
                String text = zh(item.asText(""));
                if (text.isBlank() || "...".equals(text)) continue;
                arr.add(text);
            }
        }
        return arr;
    }

    private String zh(String s) {
        if (s == null) return "";
        return s.trim();
    }

    private String toJson(JsonNode node) {
        try {
            return objectMapper.writeValueAsString(node);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }
}
