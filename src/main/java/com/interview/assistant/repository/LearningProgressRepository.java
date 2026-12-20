package com.interview.assistant.repository;

import com.interview.assistant.entity.LearningProgress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LearningProgressRepository extends JpaRepository<LearningProgress, Long> {
    Optional<LearningProgress> findByTopicKey(String topicKey);
}
