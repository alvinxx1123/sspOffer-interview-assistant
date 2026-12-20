package com.interview.assistant.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** 按知识点聚合的长期练习记忆。 */
@Entity
@Table(name = "learning_progress", uniqueConstraints =
        @UniqueConstraint(name = "uk_learning_topic", columnNames = "topic_key"))
public class LearningProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "topic_key", nullable = false, length = 512)
    private String topicKey;

    @Column(nullable = false, length = 120)
    private String topic;

    @Column(length = 40)
    private String category;

    private int attempts;
    private int strongCount;
    private int mediumCount;
    private int weakCount;
    private int hintCount;

    @Column(length = 20)
    private String lastSignal;

    private LocalDateTime lastPracticedAt;
    private LocalDateTime nextReviewAt;
    private Long evidenceTurnId;

    @Column(columnDefinition = "TEXT")
    private String lastQuestion;

    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime updatedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTopicKey() { return topicKey; }
    public void setTopicKey(String topicKey) { this.topicKey = topicKey; }
    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public int getStrongCount() { return strongCount; }
    public void setStrongCount(int strongCount) { this.strongCount = strongCount; }
    public int getMediumCount() { return mediumCount; }
    public void setMediumCount(int mediumCount) { this.mediumCount = mediumCount; }
    public int getWeakCount() { return weakCount; }
    public void setWeakCount(int weakCount) { this.weakCount = weakCount; }
    public int getHintCount() { return hintCount; }
    public void setHintCount(int hintCount) { this.hintCount = hintCount; }
    public String getLastSignal() { return lastSignal; }
    public void setLastSignal(String lastSignal) { this.lastSignal = lastSignal; }
    public LocalDateTime getLastPracticedAt() { return lastPracticedAt; }
    public void setLastPracticedAt(LocalDateTime lastPracticedAt) { this.lastPracticedAt = lastPracticedAt; }
    public LocalDateTime getNextReviewAt() { return nextReviewAt; }
    public void setNextReviewAt(LocalDateTime nextReviewAt) { this.nextReviewAt = nextReviewAt; }
    public Long getEvidenceTurnId() { return evidenceTurnId; }
    public void setEvidenceTurnId(Long evidenceTurnId) { this.evidenceTurnId = evidenceTurnId; }
    public String getLastQuestion() { return lastQuestion; }
    public void setLastQuestion(String lastQuestion) { this.lastQuestion = lastQuestion; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
