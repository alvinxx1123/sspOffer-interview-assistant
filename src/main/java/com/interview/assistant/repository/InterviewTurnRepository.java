package com.interview.assistant.repository;

import com.interview.assistant.entity.InterviewTurn;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InterviewTurnRepository extends JpaRepository<InterviewTurn, Long> {
    List<InterviewTurn> findBySessionIdOrderByCreatedAtAscIdAsc(String sessionId);

    Optional<InterviewTurn> findFirstBySessionIdAndTurnId(String sessionId, String turnId);

    void deleteBySessionId(String sessionId);
}
