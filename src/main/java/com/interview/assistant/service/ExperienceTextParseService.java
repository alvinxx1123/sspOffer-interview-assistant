package com.interview.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.capability.ExperienceCleaningCapability;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 粘贴文本面经后的统一结构化解析；模型不可用时回退到原文与规则提取。 */
@Service
public class ExperienceTextParseService {

    private static final Logger log = LoggerFactory.getLogger(ExperienceTextParseService.class);
    private static final Pattern COMPANY_PATTERN = Pattern.compile(
            "^\\s*([\\u4e00-\\u9fa5A-Za-z0-9]{2,15}?)(?:公司)?\\s*(?:后端|前端|算法|测试|Java|Go|C\\+\\+)?\\s*(?:一面|二面|三面|HR面|终面)");

    private static final String SYSTEM_PROMPT = """
            你是面经整理助手。从用户粘贴的面试记录中提取信息，只输出 JSON，不要 markdown。
            输出字段：
            {
              "company": "公司名",
              "department": "部门",
              "position": "岗位",
              "type": "校招/社招/实习",
              "content": "面经整体概要",
              "internshipExperiences": ["实习追问1"],
              "projectExperiences": ["项目追问1"],
              "baguQuestions": "每道八股一行",
              "llmQuestions": "每道大模型问题一行",
              "algorithmQuestions": "每道算法题一行",
              "algorithmLink": "原题链接，没有为空"
            }
            规则：
            1. 保留原文中的技术问题和关键细节，不要编造公司、部门或题目。
            2. baguQuestions、llmQuestions、algorithmQuestions 每道题单独一行，保留题号备注。
            3. 原文没有的信息留空字符串或空数组。
            """;

    private final ChatLanguageModel chatModel;
    private final SkillPackService skillPackService;
    private final ExperienceCleaningCapability cleaningCapability;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private volatile ExperienceParser parser;

    public ExperienceTextParseService(@Qualifier("questionChatModel") ChatLanguageModel chatModel,
                                      SkillPackService skillPackService,
                                      ExperienceCleaningCapability cleaningCapability) {
        this.chatModel = chatModel;
        this.skillPackService = skillPackService;
        this.cleaningCapability = cleaningCapability;
    }

    public interface ExperienceParser {
        @SystemMessage(SYSTEM_PROMPT)
        @UserMessage("""
                请解析以下面经文本：
                {{text}}

                【清洗补充规则】
                {{skill}}
                """)
        String parse(@V("text") String text, @V("skill") String skill);
    }

    public Map<String, Object> parse(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("请粘贴面经文本");
        }
        try {
            String skill = skillPackService.getPromptAddendum("experience-cleaning-skill");
            String raw = parser().parse(text.trim(), skill != null ? skill : "");
            Map<String, Object> parsed = readMap(raw);
            if (parsed == null) throw new IllegalStateException("模型未返回有效 JSON");
            normalize(parsed);
            cleaningCapability.cleanParsedPayload(parsed);
            if (String.valueOf(parsed.getOrDefault("content", "")).isBlank()) {
                parsed.put("content", text.trim());
            }
            parsed.put("parseMode", "model");
            return parsed;
        } catch (Exception e) {
            log.warn("文本面经模型解析失败，回退规则解析: {}", e.getMessage());
            Map<String, Object> fallback = fallback(text.trim());
            fallback.put("parseMode", "heuristic");
            return fallback;
        }
    }

    private ExperienceParser parser() {
        if (parser == null) {
            synchronized (this) {
                if (parser == null) {
                    parser = AiServices.builder(ExperienceParser.class).chatLanguageModel(chatModel).build();
                }
            }
        }
        return parser;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readMap(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String text = raw.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) text = text.substring(start, end + 1);
        try {
            return objectMapper.readValue(text, Map.class);
        } catch (Exception e) {
            return null;
        }
    }

    private void normalize(Map<String, Object> parsed) {
        for (String key : List.of("baguQuestions", "llmQuestions", "algorithmQuestions")) {
            Object value = parsed.get(key);
            if (value == null) continue;
            String text = String.valueOf(value).replace("|", " ").trim();
            List<String> lines = new ArrayList<>();
            for (String part : text.split("\\r?\\n|\\u2028|\\u2029")) {
                String line = part.trim();
                if (!line.isEmpty()) lines.add(line);
            }
            parsed.put(key, String.join("\n", lines));
        }
    }

    private Map<String, Object> fallback(String text) {
        Map<String, Object> parsed = new LinkedHashMap<>();
        parsed.put("company", extractCompany(text));
        parsed.put("department", "");
        parsed.put("position", "");
        parsed.put("type", "");
        parsed.put("content", text);
        parsed.put("internshipExperiences", List.of());
        parsed.put("projectExperiences", List.of());
        List<String> algorithm = new ArrayList<>();
        List<String> bagu = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim().replaceFirst("^\\d+[.、)]\\s*", "");
            if (line.length() < 4) continue;
            if (line.contains("算法") || line.contains("手撕") || line.contains("LeetCode") || line.contains("力扣")) {
                algorithm.add(line);
            } else if (line.contains("？") || line.contains("?") || line.matches(".*(如何|怎么|为什么|原理|区别|介绍|说说|讲一下).*")) {
                bagu.add(line);
            }
        }
        parsed.put("baguQuestions", String.join("\n", bagu));
        parsed.put("llmQuestions", "");
        parsed.put("algorithmQuestions", String.join("\n", algorithm));
        parsed.put("algorithmLink", "");
        return parsed;
    }

    private String extractCompany(String text) {
        String[] lines = text.split("\\r?\\n");
        for (int i = 0; i < Math.min(lines.length, 3); i++) {
            Matcher matcher = COMPANY_PATTERN.matcher(lines[i]);
            if (matcher.find()) return matcher.group(1).trim();
        }
        return "";
    }
}
