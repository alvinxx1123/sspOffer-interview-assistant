package com.interview.assistant.repository;

import com.interview.assistant.entity.ExperienceQuestion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExperienceQuestionRepository extends JpaRepository<ExperienceQuestion, Long> {
    List<ExperienceQuestion> findByExperienceIdOrderByOrderIndexAscIdAsc(Long experienceId);

    void deleteByExperienceId(Long experienceId);

    void deleteByExperienceIdAndManualFalse(Long experienceId);
}
