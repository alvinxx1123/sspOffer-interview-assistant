package com.interview.assistant.service;

import com.interview.assistant.entity.AgentRunTrace;
import com.interview.assistant.repository.AgentRunTraceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AgentRunTraceService {

    private static final Logger log = LoggerFactory.getLogger(AgentRunTraceService.class);

    private final AgentRunTraceRepository repository;

    public AgentRunTraceService(AgentRunTraceRepository repository) {
        this.repository = repository;
    }

    public void record(String traceId,
                       String surface,
                       String sessionId,
                       String agentName,
                       String phase,
                       String userMessage,
                       String requestJson,
                       String responseJson,
                       String status,
                       String errorMessage,
                       long latencyMs) {
        try {
            AgentRunTrace trace = new AgentRunTrace();
            trace.setTraceId(limit(traceId, 64));
            trace.setSurface(limit(surface, 80));
            trace.setSessionId(limit(sessionId, 120));
            trace.setAgentName(limit(agentName, 120));
            trace.setPhase(limit(phase, 120));
            trace.setUserMessage(limit(userMessage, 4000));
            trace.setRequestJson(limit(requestJson, 12000));
            trace.setResponseJson(limit(responseJson, 12000));
            trace.setStatus(limit(status, 40));
            trace.setErrorMessage(limit(errorMessage, 4000));
            trace.setLatencyMs(latencyMs);
            repository.save(trace);
        } catch (Exception e) {
            log.warn("AgentRun trace persistence failed", e);
        }
    }

    public List<AgentRunTrace> latest() {
        return repository.findTop50ByOrderByCreatedAtDesc();
    }

    public List<AgentRunTrace> findByTraceId(String traceId) {
        return repository.findByTraceIdOrderByCreatedAtAsc(traceId);
    }

    private String limit(String value, int max) {
        if (value == null) return null;
        return value.length() > max ? value.substring(0, max) + "..." : value;
    }
}
