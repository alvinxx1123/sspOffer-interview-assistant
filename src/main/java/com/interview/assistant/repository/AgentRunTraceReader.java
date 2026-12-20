package com.interview.assistant.repository;

import com.interview.assistant.entity.AgentRunTrace;

import java.util.List;

public interface AgentRunTraceReader {

    List<AgentRunTrace> findTop50ByOrderByCreatedAtDesc();
}
