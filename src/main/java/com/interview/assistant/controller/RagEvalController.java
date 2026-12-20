package com.interview.assistant.controller;

import com.interview.assistant.model.RagEvalReport;
import com.interview.assistant.service.RagEvalService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rag-evals")
@CrossOrigin
public class RagEvalController {

    private final RagEvalService ragEvalService;

    public RagEvalController(RagEvalService ragEvalService) {
        this.ragEvalService = ragEvalService;
    }

    @GetMapping("/run")
    public ResponseEntity<RagEvalReport> runGet() {
        return ResponseEntity.ok(ragEvalService.runEval());
    }

    @PostMapping("/run")
    public ResponseEntity<RagEvalReport> runPost() {
        return ResponseEntity.ok(ragEvalService.runEval());
    }
}
