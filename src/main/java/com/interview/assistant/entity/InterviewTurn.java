package com.interview.assistant.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** 一次可练习、可评分、可复盘的面试问答轮次。 */
@Entity
@Table(name = "interview_turns", indexes = {
        @Index(name = "idx_turn_session", columnList = "session_id"),
        @Index(name = "idx_turn_turn", columnList = "turn_id")
}, uniqueConstraints = @UniqueConstraint(name = "uk_interview_turn", columnNames = {"session_id", "turn_id"}))
public class InterviewTurn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false, length = 120)
    private String sessionId;

    @Column(name = "turn_id", nullable = false, length = 64)
    private String turnId;

    @Column(name = "question_order")
    private int questionOrder;

    @Column(columnDefinition = "TEXT")
    private String question;

    @Column(columnDefinition = "TEXT")
    private String answer;

    @Column(columnDefinition = "TEXT")
    private String assistantReply;

    @Column(columnDefinition = "TEXT")
    private String assessmentJson;

    @Column(columnDefinition = "TEXT")
    private String evidenceJson;

    @Column(nullable = false, length = 20)
    private String status = "COMPLETED";

    @Column(name = "hint_used")
    private boolean hintUsed;

    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getTurnId() { return turnId; }
    public void setTurnId(String turnId) { this.turnId = turnId; }
    public int getQuestionOrder() { return questionOrder; }
    public void setQuestionOrder(int questionOrder) { this.questionOrder = questionOrder; }
    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }
    public String getAssistantReply() { return assistantReply; }
    public void setAssistantReply(String assistantReply) { this.assistantReply = assistantReply; }
    public String getAssessmentJson() { return assessmentJson; }
    public void setAssessmentJson(String assessmentJson) { this.assessmentJson = assessmentJson; }
    public String getEvidenceJson() { return evidenceJson; }
    public void setEvidenceJson(String evidenceJson) { this.evidenceJson = evidenceJson; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public boolean isHintUsed() { return hintUsed; }
    public void setHintUsed(boolean hintUsed) { this.hintUsed = hintUsed; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
