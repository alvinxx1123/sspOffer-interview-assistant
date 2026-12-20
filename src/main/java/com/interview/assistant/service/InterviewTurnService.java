package com.interview.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.entity.InterviewTurn;
import com.interview.assistant.model.InterviewTurnAssessment;
import com.interview.assistant.repository.InterviewTurnRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** 保存每一次有效问答，供逐题报告、恢复和后续学习记忆使用。 */
@Service
public class InterviewTurnService {

    private final InterviewTurnRepository repository;
    private final LearningProgressService learningProgressService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public InterviewTurnService(InterviewTurnRepository repository, LearningProgressService learningProgressService) {
        this.repository = repository;
        this.learningProgressService = learningProgressService;
    }

    @Transactional
    public InterviewTurn record(String sessionId, String turnId, int questionOrder, String question,
                                String answer, String assistantReply, InterviewTurnAssessment assessment,
                                boolean hintUsed) {
        if (sessionId == null || sessionId.isBlank() || answer == null || answer.isBlank()) return null;
        String effectiveTurnId = turnId != null && !turnId.isBlank() ? turnId.trim() : UUID.randomUUID().toString();
        InterviewTurn turn = repository.findFirstBySessionIdAndTurnId(sessionId, effectiveTurnId)
                .orElseGet(InterviewTurn::new);
        turn.setSessionId(sessionId);
        turn.setTurnId(effectiveTurnId);
        turn.setQuestionOrder(questionOrder);
        turn.setQuestion(question);
        turn.setAnswer(answer);
        turn.setAssistantReply(assistantReply);
        turn.setAssessmentJson(assessmentJson(assessment));
        turn.setHintUsed(hintUsed);
        turn.setStatus("COMPLETED");
        InterviewTurn saved = repository.save(turn);
        if (learningProgressService != null) {
            learningProgressService.recordTurn(saved, assessment);
        }
        return saved;
    }

    public List<InterviewTurn> list(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return List.of();
        return repository.findBySessionIdOrderByCreatedAtAscIdAsc(sessionId);
    }

    @Transactional
    public void deleteBySession(String sessionId) {
        if (sessionId != null && !sessionId.isBlank()) repository.deleteBySessionId(sessionId);
    }

    public String buildTranscript(List<InterviewTurn> turns) {
        if (turns == null || turns.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        int order = 1;
        for (InterviewTurn turn : turns) {
            sb.append("第").append(order++).append("题：").append(safe(turn.getQuestion())).append('\n');
            sb.append("候选人：").append(safe(turn.getAnswer())).append('\n');
            if (turn.getAssistantReply() != null && !turn.getAssistantReply().isBlank()) {
                sb.append("面试官：").append(turn.getAssistantReply()).append('\n');
            }
            sb.append('\n');
        }
        return sb.toString().trim();
    }

    private String assessmentJson(InterviewTurnAssessment assessment) {
        if (assessment == null) return "{}";
        try {
            return objectMapper.writeValueAsString(assessment);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String safe(String value) {
        return value != null ? value : "";
    }
}
