package com.interview.assistant.repository;

import com.interview.assistant.entity.InterviewEmbeddingEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InterviewEmbeddingEntryRepository extends JpaRepository<InterviewEmbeddingEntry, Long>, InterviewEmbeddingEntryStore {

    Optional<InterviewEmbeddingEntry> findByStoreId(String storeId);

    List<InterviewEmbeddingEntry> findByExperienceId(String experienceId);
}
