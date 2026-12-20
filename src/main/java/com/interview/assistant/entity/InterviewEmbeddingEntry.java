package com.interview.assistant.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "interview_embedding_entries", indexes = {
        @Index(name = "idx_embedding_store_id", columnList = "store_id", unique = true),
        @Index(name = "idx_embedding_experience_id", columnList = "experience_id"),
        @Index(name = "idx_embedding_company_dept", columnList = "company,department"),
        @Index(name = "idx_embedding_type", columnList = "chunk_type")
})
public class InterviewEmbeddingEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false, unique = true, length = 64)
    private String storeId;

    @Column(name = "experience_id", length = 64)
    private String experienceId;

    private String company;

    private String department;

    private String position;

    private String source;

    @Column(name = "citation_id", length = 64)
    private String citationId;

    @Column(name = "chunk_type", length = 80)
    private String type;

    @Column(columnDefinition = "TEXT")
    private String segmentText;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String vectorText;

    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getStoreId() { return storeId; }
    public void setStoreId(String storeId) { this.storeId = storeId; }
    public String getExperienceId() { return experienceId; }
    public void setExperienceId(String experienceId) { this.experienceId = experienceId; }
    public String getCompany() { return company; }
    public void setCompany(String company) { this.company = company; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getPosition() { return position; }
    public void setPosition(String position) { this.position = position; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getCitationId() { return citationId; }
    public void setCitationId(String citationId) { this.citationId = citationId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getSegmentText() { return segmentText; }
    public void setSegmentText(String segmentText) { this.segmentText = segmentText; }
    public String getVectorText() { return vectorText; }
    public void setVectorText(String vectorText) { this.vectorText = vectorText; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
