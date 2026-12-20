package com.interview.assistant.repository;

import com.interview.assistant.entity.AgentRunTrace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AgentRunTraceRepository extends JpaRepository<AgentRunTrace, Long>, AgentRunTraceReader {

    List<AgentRunTrace> findTop50ByOrderByCreatedAtDesc();

    List<AgentRunTrace> findByTraceIdOrderByCreatedAtAsc(String traceId);

    void deleteBySessionId(String sessionId);
}
