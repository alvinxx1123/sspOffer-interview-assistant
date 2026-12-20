package com.interview.assistant.controller;

import com.interview.assistant.model.AgentEvalReport;
import com.interview.assistant.service.AgentEvalHarnessService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/agent-evals")
@CrossOrigin
public class AgentEvalController {

    private final AgentEvalHarnessService harnessService;

    public AgentEvalController(AgentEvalHarnessService harnessService) {
        this.harnessService = harnessService;
    }

    @GetMapping("/run")
    public ResponseEntity<AgentEvalReport> runGet() {
        return ResponseEntity.ok(harnessService.runLatestTraceEvals());
    }

    @PostMapping("/run")
    public ResponseEntity<AgentEvalReport> runPost() {
        return ResponseEntity.ok(harnessService.runLatestTraceEvals());
    }
}
