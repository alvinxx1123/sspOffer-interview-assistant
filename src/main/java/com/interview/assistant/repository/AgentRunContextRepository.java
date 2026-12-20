package com.interview.assistant.repository;

import com.interview.assistant.entity.AgentRunContextEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentRunContextRepository extends JpaRepository<AgentRunContextEntity, String> {
    void deleteBySessionId(String sessionId);
}
