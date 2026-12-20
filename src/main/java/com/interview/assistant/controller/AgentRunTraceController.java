package com.interview.assistant.controller;

import com.interview.assistant.entity.AgentRunTrace;
import com.interview.assistant.service.AgentRunTraceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/agent-runs")
@CrossOrigin
public class AgentRunTraceController {

    private final AgentRunTraceService traceService;

    public AgentRunTraceController(AgentRunTraceService traceService) {
        this.traceService = traceService;
    }

    @GetMapping
    public ResponseEntity<List<AgentRunTrace>> latest() {
        return ResponseEntity.ok(traceService.latest());
    }

    @GetMapping("/{traceId}")
    public ResponseEntity<List<AgentRunTrace>> byTraceId(@PathVariable String traceId) {
        return ResponseEntity.ok(traceService.findByTraceId(traceId));
    }
}
