package com.interview.assistant.controller;

import com.interview.assistant.service.ToolRegistryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tools")
public class ToolRegistryController {

    private final ToolRegistryService toolRegistryService;

    public ToolRegistryController(ToolRegistryService toolRegistryService) {
        this.toolRegistryService = toolRegistryService;
    }

    @GetMapping
    public ResponseEntity<?> list() {
        return ResponseEntity.ok(toolRegistryService.list());
    }
}
