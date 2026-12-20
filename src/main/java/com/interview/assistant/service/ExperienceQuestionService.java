package com.interview.assistant.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.entity.ExperienceQuestion;
import com.interview.assistant.entity.InterviewExperience;
import com.interview.assistant.repository.ExperienceQuestionRepository;
import com.interview.assistant.repository.InterviewExperienceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 把面经字段拆成稳定的一道道题目，供直接练习和后续训练记录关联。
 * 现有面经仍在原字段上保存；这里负责生成可查询的结构化视图，兼容旧数据。
 */
@Service
public class ExperienceQuestionService {

    private final ExperienceQuestionRepository questionRepository;
    private final InterviewExperienceRepository experienceRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ExperienceQuestionService(ExperienceQuestionRepository questionRepository,
                                     InterviewExperienceRepository experienceRepository) {
        this.questionRepository = questionRepository;
        this.experienceRepository = experienceRepository;
    }

    @Transactional
    public void syncForExperience(InterviewExperience experience) {
        if (experience == null || experience.getId() == null) return;
        questionRepository.deleteByExperienceId(experience.getId());
        questionRepository.flush();
        questionRepository.saveAll(buildQuestions(experience));
    }

    @Transactional
    public void deleteForExperience(Long experienceId) {
        if (experienceId != null) questionRepository.deleteByExperienceId(experienceId);
    }

    @Transactional
    public List<ExperienceQuestion> list(Long experienceId) {
        if (experienceId == null) return List.of();
        List<ExperienceQuestion> questions = questionRepository.findByExperienceIdOrderByOrderIndexAscIdAsc(experienceId);
        if (!questions.isEmpty()) return questions;
        InterviewExperience experience = experienceRepository.findById(experienceId).orElse(null);
        if (experience == null) return List.of();
        syncForExperience(experience);
        return questionRepository.findByExperienceIdOrderByOrderIndexAscIdAsc(experienceId);
    }

    @Transactional
    public Map<String, Object> buildPracticePayload(Long experienceId) {
        InterviewExperience experience = experienceRepository.findById(experienceId).orElse(null);
        if (experience == null) return Map.of();
        List<ExperienceQuestion> questions = list(experienceId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("experienceId", experienceId);
        payload.put("company", experience.getCompany() != null ? experience.getCompany() : "");
        payload.put("department", experience.getDepartment() != null ? experience.getDepartment() : "");
        payload.put("position", experience.getPosition() != null ? experience.getPosition() : "");
        payload.put("questions", questions);
        payload.put("questionText", formatQuestions(questions));
        return payload;
    }

    public String formatQuestions(List<ExperienceQuestion> questions) {
        StringBuilder sb = new StringBuilder();
        int order = 1;
        for (ExperienceQuestion question : questions) {
            if (question == null || question.getQuestion() == null || question.getQuestion().isBlank()) continue;
            sb.append(order++).append(". [").append(question.getCategory()).append("] ")
                    .append(question.getQuestion().trim()).append('\n');
        }
        return sb.toString().trim();
    }

    private List<ExperienceQuestion> buildQuestions(InterviewExperience exp) {
        List<ExperienceQuestion> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        add(result, seen, exp, "实习", parseList(exp.getInternshipExperiences(), false),
                parseList(exp.getInternshipAnswers(), true), List.of(), null);
        List<String> projects = parseList(exp.getProjectExperiences(), false);
        if (projects.isEmpty()) projects = parseList(exp.getProjectExperience(), false);
        add(result, seen, exp, "项目", projects,
                parseList(exp.getProjectAnswers(), true), List.of(), null);
        add(result, seen, exp, "八股", parseList(exp.getBaguQuestions(), false),
                parseList(exp.getBaguAnswers(), true), List.of(), null);
        add(result, seen, exp, "大模型", parseList(exp.getLlmQuestions(), false),
                List.of(), List.of(), null);
        add(result, seen, exp, "算法", parseList(exp.getAlgorithmQuestions(), false),
                List.of(), parseList(exp.getAlgorithmLinks(), true), exp.getAlgorithmLink());
        if (result.isEmpty()) {
            List<String> fallback = extractQuestionsFromContent(exp.getContent());
            add(result, seen, exp, "其他", fallback, List.of(), List.of(), null);
        }
        for (int i = 0; i < result.size(); i++) {
            result.get(i).setOrderIndex(i);
        }
        return result;
    }

    private void add(List<ExperienceQuestion> result, Set<String> seen, InterviewExperience exp,
                     String category, List<String> questions, List<String> answers,
                     List<String> links, String fallbackLink) {
        for (int i = 0; i < questions.size(); i++) {
            String question = cleanQuestion(questions.get(i));
            if (question.isBlank()) continue;
            String key = category + "|" + question;
            if (!seen.add(key)) continue;
            ExperienceQuestion entity = new ExperienceQuestion();
            entity.setExperienceId(exp.getId());
            entity.setCategory(category);
            entity.setQuestion(question);
            if (i < answers.size() && answers.get(i) != null && !answers.get(i).isBlank()) {
                entity.setAnswer(answers.get(i).trim());
            }
            if (i < links.size() && links.get(i) != null && !links.get(i).isBlank()) {
                entity.setLink(links.get(i).trim());
            } else if (i == 0 && fallbackLink != null && !fallbackLink.isBlank()) {
                entity.setLink(fallbackLink.trim());
            }
            result.add(entity);
        }
    }

    private String cleanQuestion(String value) {
        if (value == null) return "";
        return value.replaceFirst("^\\s*\\d+[.、)]\\s*", "").replaceAll("\\s+", " ").trim();
    }

    /** 支持旧数据中的 JSON 数组、前端写入的 JSON 字符串和普通换行文本。 */
    private List<String> parseList(String value, boolean preserveEmpty) {
        if (value == null || value.isBlank()) return List.of();
        String text = value.trim();
        if (text.startsWith("[")) {
            try {
                JsonNode node = objectMapper.readTree(text);
                if (node.isArray()) {
                    List<String> items = new ArrayList<>();
                    for (JsonNode item : node) {
                        String itemText = item.isNull() ? "" : item.asText("");
                        if (!preserveEmpty && itemText.isBlank()) continue;
                        items.add(itemText.trim());
                    }
                    return items;
                }
            } catch (Exception ignored) {
                // 非法 JSON 当作普通文本处理。
            }
        }
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\\r?\\n")) {
            if (!preserveEmpty && line.isBlank()) continue;
            lines.add(line.trim());
        }
        return lines;
    }

    /** 纯文本面经没有结构化字段时，至少识别出明显的问题行。 */
    private List<String> extractQuestionsFromContent(String content) {
        if (content == null || content.isBlank()) return List.of();
        List<String> questions = new ArrayList<>();
        for (String raw : content.split("\\r?\\n")) {
            String line = raw.replaceFirst("^\\s*(?:\\d+[.、)]|[-*•])\\s*", "").trim();
            if (line.length() < 4) continue;
            if (line.endsWith("？") || line.endsWith("?")
                    || line.matches(".*(怎么|如何|为什么|说说|讲一下|谈谈|比较|手写|实现|设计).*")) {
                questions.add(line);
            }
        }
        return questions.size() > 12 ? questions.subList(0, 12) : questions;
    }
}
