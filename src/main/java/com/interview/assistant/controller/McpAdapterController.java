package com.interview.assistant.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.interview.assistant.model.McpJsonRpcRequest;
import com.interview.assistant.model.McpJsonRpcResponse;
import com.interview.assistant.service.McpAccessException;
import com.interview.assistant.service.McpAccessPolicyService;
import com.interview.assistant.service.McpAdapterService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;


@RestController
@RequestMapping("/api/mcp")
@CrossOrigin
public class McpAdapterController {

    private final McpAdapterService adapterService;
    private final McpAccessPolicyService accessPolicyService;

    public McpAdapterController(McpAdapterService adapterService,
                                McpAccessPolicyService accessPolicyService) {
        this.adapterService = adapterService;
        this.accessPolicyService = accessPolicyService;
    }

    @GetMapping
    public ResponseEntity<?> streamNotSupported() {
        // MCP Streamable HTTP allows a server that does not provide a GET SSE stream to return 405.
        return ResponseEntity.status(405).header("Allow", "POST").build();
    }

    @PostMapping
    public ResponseEntity<?> handle(@RequestBody(required = false) McpJsonRpcRequest request,
                                    HttpServletRequest httpRequest) {
        try {
            String principal = accessPolicyService.authenticate(
                    httpRequest.getHeader("Authorization"),
                    httpRequest.getHeader("X-MCP-Token")
            );
            accessPolicyService.checkRateLimit(principal);

            if (isNotification(request)) {
                return ResponseEntity.accepted().build();
            }

            String approvalToken = approvalToken(httpRequest, request);
            McpAdapterService.CallContext context = new McpAdapterService.CallContext(principal, approvalToken);
            return ResponseEntity.ok(adapterService.handle(request, context));
        } catch (McpAccessException e) {
            return ResponseEntity.status(e.getHttpStatus())
                    .body(McpJsonRpcResponse.error(requestId(request), e.getJsonRpcCode(), e.getMessage(), e.getData()));
        }
    }

    private boolean isNotification(McpJsonRpcRequest request) {
        return request != null
                && request.getId() == null
                && request.getMethod() != null
                && request.getMethod().startsWith("notifications/");
    }

    private String approvalToken(HttpServletRequest httpRequest, McpJsonRpcRequest request) {
        String header = httpRequest.getHeader("X-MCP-Approval");
        if (header != null && !header.isBlank()) {
            return header.trim();
        }
        JsonNode meta = request != null && request.getParams() != null ? request.getParams().path("_meta") : null;
        if (meta == null || meta.isMissingNode() || meta.isNull()) {
            return "";
        }
        if (meta.has("approvalToken")) {
            return meta.get("approvalToken").asText("");
        }
        if (meta.has("sspoffer/approvalToken")) {
            return meta.get("sspoffer/approvalToken").asText("");
        }
        return "";
    }

    private JsonNode requestId(McpJsonRpcRequest request) {
        return request != null ? request.getId() : null;
    }
}
