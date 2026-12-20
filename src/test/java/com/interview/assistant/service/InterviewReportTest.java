package com.interview.assistant.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.interview.assistant.entity.InterviewTurn;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InterviewReportTest {

    @Test
    void sessionEvaluationShouldReceiveTailBeyondPerAnswerLimit() {
        InterviewScoringAgentService service = new InterviewScoringAgentService(null, null,
                new SkillPackService(new SkillRegistryService()));
        AtomicReference<String> scoredAnswer = new AtomicReference<>();
        InterviewScoringAgentService.EvaluationAgent fake = (question, answer, resume, rag, skill) -> {
            scoredAnswer.set(answer);
            return "{\"overall\":80,\"scores\":{},\"summary\":\"有效回答\",\"strengths\":[],"
                    + "\"weaknesses\":[],\"improvements\":[],\"keyPointsMissing\":[],\"studyTopics\":[]}";
        };
        ReflectionTestUtils.setField(service, "evaluationAgent", fake);
        String transcript = "第1轮候选人：" + "前文".repeat(1200) + "末尾关键证据";

        service.evaluateSession(transcript, "简历");

        assertTrue(scoredAnswer.get().contains("末尾关键证据"),
                "整场报告必须看到超过单题 2000 字符限制的末尾回答");
    }

    @Test
    void reportMapperShouldSerializeTurnTimestamps() {
        InterviewCoachingService coaching = new InterviewCoachingService(null, null, null, null, null, null);
        ObjectMapper mapper = (ObjectMapper) ReflectionTestUtils.getField(coaching, "objectMapper");
        InterviewTurn turn = new InterviewTurn();
        turn.setCreatedAt(LocalDateTime.now());

        assertDoesNotThrow(() -> mapper.valueToTree(List.of(turn)));
    }

    @Test
    void nextPracticeShouldUseStudyTopicsAndFallbackToMissingPoints() throws Exception {
        InterviewCoachingService coaching = new InterviewCoachingService(null, null, null, null, null, null);
        ObjectNode report = new ObjectMapper().createObjectNode();
        report.putArray("studyTopics").add("缓存一致性").add("并发控制");
        report.putArray("keyPointsMissing").add("失败场景");

        JsonNode next = ReflectionTestUtils.invokeMethod(coaching, "buildNextPractice", report);

        assertEquals(2, next.path("items").size());
        assertEquals("缓存一致性", next.path("items").get(0).path("topic").asText());
        assertTrue(next.path("items").get(0).path("action").asText().contains("缓存一致性"));
        assertTrue(next.path("summary").asText().contains("缓存一致性"));

        ObjectNode fallback = new ObjectMapper().createObjectNode();
        fallback.putArray("keyPointsMissing").add("失败场景");
        JsonNode fallbackNext = ReflectionTestUtils.invokeMethod(coaching, "buildNextPractice", fallback);
        assertEquals("失败场景", fallbackNext.path("items").get(0).path("topic").asText());
    }

    @Test
    void firstSessionComparisonShouldNotClaimImprovement() throws Exception {
        InterviewCoachingService coaching = new InterviewCoachingService(null, null, null, null, null, null);
        ObjectNode current = new ObjectMapper().createObjectNode();
        current.put("overall", 80);
        current.set("scores", new ObjectMapper().createObjectNode().put("depth", 8));

        JsonNode comparison = ReflectionTestUtils.invokeMethod(coaching, "buildHistoryComparison",
                current, List.of(), "s1", 80, 0, 0);

        assertEquals(0, comparison.path("historySampleSize").asInt());
        assertFalse(comparison.has("improvedAreas"), "首场没有历史样本时不能生成维度提升项");
        assertTrue(comparison.path("summary").asText().contains("能力基线"));
    }
}
