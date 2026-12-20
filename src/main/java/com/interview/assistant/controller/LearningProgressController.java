package com.interview.assistant.controller;

import com.interview.assistant.service.LearningProgressService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/interviews/learning-progress")
@CrossOrigin
public class LearningProgressController {

    private final LearningProgressService learningProgressService;

    public LearningProgressController(LearningProgressService learningProgressService) {
        this.learningProgressService = learningProgressService;
    }

    @GetMapping
    public ResponseEntity<?> list() {
        return ResponseEntity.ok(learningProgressService.list());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        learningProgressService.delete(id);
        return ResponseEntity.ok(Map.of("ok", true));
    }
}
