package com.interview.assistant.controller;

import com.interview.assistant.service.SkillActivationService;
import com.interview.assistant.service.ToolRegistryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tools")
public class ToolRegistryController {

    private final ToolRegistryService toolRegistryService;
    private final SkillActivationService skillActivationService;

    public ToolRegistryController(ToolRegistryService toolRegistryService,
                                  SkillActivationService skillActivationService) {
        this.toolRegistryService = toolRegistryService;
        this.skillActivationService = skillActivationService;
    }

    @GetMapping
    public ResponseEntity<?> list() {
        return ResponseEntity.ok(toolRegistryService.list());
    }

    @GetMapping("/route")
    public ResponseEntity<?> route(@RequestParam String message) {
        var skills = skillActivationService.activateForTools(message);
        return ResponseEntity.ok(java.util.Map.of(
                "skillIds", skills.getSkillIds(),
                "toolScopes", skills.getToolScopes(),
                "permissions", skills.getPermissions(),
                "reasons", skills.getReasons()
        ));
    }
}
