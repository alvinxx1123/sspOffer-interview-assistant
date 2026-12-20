package com.interview.assistant.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/** 从一篇面经中拆分出的可练习问题。 */
@Entity
@Table(name = "experience_questions", indexes = {
        @Index(name = "idx_eq_experience", columnList = "experience_id")
})
public class ExperienceQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "experience_id", nullable = false)
    private Long experienceId;

    @JsonIgnore
    @Column(columnDefinition = "TEXT")
    private String originKey;

    @Column(nullable = false, length = 40)
    private String category;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String question;

    @Column(columnDefinition = "TEXT")
    private String answer;

    @Column(length = 512)
    private String link;

    @Column(name = "order_index", nullable = false)
    private int orderIndex;

    /** 用户手工新增或修改过的题目，后续同步旧字段时保留。 */
    @Column(nullable = false)
    private boolean manual;

    @Column(nullable = false)
    private boolean favorite;

    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getExperienceId() { return experienceId; }
    public void setExperienceId(Long experienceId) { this.experienceId = experienceId; }
    public String getOriginKey() { return originKey; }
    public void setOriginKey(String originKey) { this.originKey = originKey; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }
    public String getLink() { return link; }
    public void setLink(String link) { this.link = link; }
    public int getOrderIndex() { return orderIndex; }
    public void setOrderIndex(int orderIndex) { this.orderIndex = orderIndex; }
    public boolean isManual() { return manual; }
    public void setManual(boolean manual) { this.manual = manual; }
    public boolean isFavorite() { return favorite; }
    public void setFavorite(boolean favorite) { this.favorite = favorite; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
