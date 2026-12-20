package com.interview.assistant.repository;

import com.interview.assistant.entity.InterviewEmbeddingEntry;

import java.util.List;
import java.util.Optional;

public interface InterviewEmbeddingEntryStore {

    InterviewEmbeddingEntry save(InterviewEmbeddingEntry entry);

    List<InterviewEmbeddingEntry> findAll();

    Optional<InterviewEmbeddingEntry> findByStoreId(String storeId);

    List<InterviewEmbeddingEntry> findByExperienceId(String experienceId);

    void delete(InterviewEmbeddingEntry entry);

    void deleteAll();

    void deleteAll(Iterable<? extends InterviewEmbeddingEntry> entries);
}
