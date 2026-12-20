package com.interview.assistant.entity;

import com.fasterxml.jackson.annotation.JsonView;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "interview_chat_sessions", indexes = @Index(columnList = "session_id", unique = true))
public class InterviewChatSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @JsonView(Views.List.class)
    private Long id;

    @Column(name = "session_id", unique = true, nullable = false)
    @JsonView(Views.List.class)
    private String sessionId;

    @Column(columnDefinition = "TEXT")
    @JsonView(Views.List.class)
    private String questions;

    @Column(columnDefinition = "TEXT")
    @JsonView(Views.Detail.class)
    private String resume;

    @JsonView(Views.List.class)
    private String company;

    @JsonView(Views.List.class)
    private String department;

    @JsonView(Views.List.class)
    private String position;

    @JsonView(Views.List.class)
    private String interviewStage;

    @JsonView(Views.List.class)
    private String interviewMode;

    @JsonView(Views.List.class)
    private Long resumeId;

    /** 直接练习模式下绑定的面经与题目；普通生成会话为空。 */
    @JsonView(Views.List.class)
    private Long experienceId;

    @JsonView(Views.List.class)
    private Long questionId;

    @JsonView(Views.List.class)
    private LocalDateTime createdAt = LocalDateTime.now();

    @JsonView(Views.List.class)
    private LocalDateTime endedAt;

    // --------- 面试报告/评分（会话结束后生成） ---------

    @JsonView(Views.List.class)
    private Integer overallScore; // 0-100

    @JsonView(Views.List.class)
    private Integer improvementDelta; // 相对历史均值的提升/下降

    @Column(columnDefinition = "TEXT")
    @JsonView(Views.Detail.class)
    private String reportJson; // 结构化报告 JSON

    @Column(columnDefinition = "TEXT")
    @JsonView(Views.Detail.class)
    private String reportSummary; // 人类可读总结

    @Column(length = 20)
    @JsonView(Views.List.class)
    private String reportStatus; // PENDING / GENERATING / COMPLETED / FAILED / INSUFFICIENT

    @Column(length = 500)
    @JsonView(Views.Detail.class)
    private String reportError;

    @Column(columnDefinition = "TEXT")
    @JsonView(Views.Detail.class)
    private String planJson; // 结构化面试计划 JSON

    @JsonView(Views.Detail.class)
    private Integer currentQuestionOrder;

    @Column(columnDefinition = "TEXT")
    @JsonView(Views.Detail.class)
    private String stateJson; // 面试运行态 JSON

    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    @JsonView(Views.Detail.class)
    private List<InterviewChatMessage> messages = new ArrayList<>();

    public static class Views {
        public interface List {}
        public interface Detail extends List {}
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getQuestions() { return questions; }
    public void setQuestions(String questions) { this.questions = questions; }
    public String getResume() { return resume; }
    public void setResume(String resume) { this.resume = resume; }
    public String getCompany() { return company; }
    public void setCompany(String company) { this.company = company; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getPosition() { return position; }
    public void setPosition(String position) { this.position = position; }
    public String getInterviewStage() { return interviewStage; }
    public void setInterviewStage(String interviewStage) { this.interviewStage = interviewStage; }
    public String getInterviewMode() { return interviewMode; }
    public void setInterviewMode(String interviewMode) { this.interviewMode = interviewMode; }
    public Long getResumeId() { return resumeId; }
    public void setResumeId(Long resumeId) { this.resumeId = resumeId; }
    public Long getExperienceId() { return experienceId; }
    public void setExperienceId(Long experienceId) { this.experienceId = experienceId; }
    public Long getQuestionId() { return questionId; }
    public void setQuestionId(Long questionId) { this.questionId = questionId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getEndedAt() { return endedAt; }
    public void setEndedAt(LocalDateTime endedAt) { this.endedAt = endedAt; }

    public Integer getOverallScore() { return overallScore; }
    public void setOverallScore(Integer overallScore) { this.overallScore = overallScore; }
    public Integer getImprovementDelta() { return improvementDelta; }
    public void setImprovementDelta(Integer improvementDelta) { this.improvementDelta = improvementDelta; }
    public String getReportJson() { return reportJson; }
    public void setReportJson(String reportJson) { this.reportJson = reportJson; }
    public String getReportSummary() { return reportSummary; }
    public void setReportSummary(String reportSummary) { this.reportSummary = reportSummary; }
    public String getReportStatus() { return reportStatus; }
    public void setReportStatus(String reportStatus) { this.reportStatus = reportStatus; }
    public String getReportError() { return reportError; }
    public void setReportError(String reportError) { this.reportError = reportError; }
    public String getPlanJson() { return planJson; }
    public void setPlanJson(String planJson) { this.planJson = planJson; }
    public Integer getCurrentQuestionOrder() { return currentQuestionOrder; }
    public void setCurrentQuestionOrder(Integer currentQuestionOrder) { this.currentQuestionOrder = currentQuestionOrder; }
    public String getStateJson() { return stateJson; }
    public void setStateJson(String stateJson) { this.stateJson = stateJson; }

    public List<InterviewChatMessage> getMessages() { return messages; }
    public void setMessages(List<InterviewChatMessage> messages) { this.messages = messages; }
}
