package com.interview.assistant.controller;

import com.interview.assistant.service.McpAccessException;
import com.interview.assistant.service.McpApprovalService;
import com.interview.assistant.service.McpAccessPolicyService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/mcp/approvals")
@CrossOrigin
public class McpApprovalController {

    private final McpApprovalService approvalService;
    private final McpAccessPolicyService accessPolicyService;

    public McpApprovalController(McpApprovalService approvalService,
                                 McpAccessPolicyService accessPolicyService) {
        this.approvalService = approvalService;
        this.accessPolicyService = accessPolicyService;
    }

    @GetMapping
    public ResponseEntity<?> pending(@RequestHeader(value = "X-MCP-Approval", required = false) String approvalToken) {
        try {
            accessPolicyService.requireApproval(true, approvalToken);
            return ResponseEntity.ok(approvalService.pending());
        } catch (McpAccessException e) {
            return ResponseEntity.status(e.getHttpStatus()).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{approvalId}/approve")
    public ResponseEntity<?> approve(@PathVariable String approvalId,
                                     @RequestHeader(value = "X-MCP-Approval", required = false) String approvalToken) {
        try {
            return ResponseEntity.ok(approvalService.approve(approvalId, approvalToken));
        } catch (McpAccessException e) {
            return ResponseEntity.status(e.getHttpStatus()).body(Map.of("error", e.getMessage()));
        }
    }
}
