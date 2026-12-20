package com.interview.assistant.service;

import com.interview.assistant.entity.AgentRunContextEntity;
import com.interview.assistant.repository.AgentRunContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class AgentRunContextStore {

    private final AgentRunContextRepository repository;

    public AgentRunContextStore(AgentRunContextRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public AgentRunContextEntity save(AgentRunContextEntity context) {
        AgentRunContextEntity target = repository.findById(context.getTraceId()).orElse(context);
        if (target != context) {
            target.setSessionId(context.getSessionId());
            target.setGraphNode(context.getGraphNode());
            target.setCheckpointJson(context.getCheckpointJson());
            target.setRunStateJson(context.getRunStateJson());
            target.setInputJson(context.getInputJson());
            target.setApprovalStatus(context.getApprovalStatus());
            target.setApprovalId(context.getApprovalId());
        }
        return repository.save(target);
    }

    public Optional<AgentRunContextEntity> find(String traceId) {
        return repository.findById(traceId);
    }

    @Transactional
    public void deleteBySessionId(String sessionId) {
        repository.deleteBySessionId(sessionId);
    }

    @Transactional
    public void delete(String traceId) {
        repository.deleteById(traceId);
    }
}
