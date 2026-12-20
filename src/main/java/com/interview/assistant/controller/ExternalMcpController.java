package com.interview.assistant.controller;

import com.interview.assistant.service.ExternalMcpClientService;
import com.interview.assistant.service.ExternalMcpException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/external-mcp")
@CrossOrigin
public class ExternalMcpController {

    private final ExternalMcpClientService clientService;

    public ExternalMcpController(ExternalMcpClientService clientService) {
        this.clientService = clientService;
    }

    @GetMapping("/status")
    public ResponseEntity<?> status() {
        return ResponseEntity.ok(Map.of(
                "enabled", clientService.isEnabled(),
                "serverUrl", clientService.serverUrl(),
                "endpoint", clientService.endpoint()
        ));
    }

    @GetMapping("/tools")
    public ResponseEntity<?> tools() {
        return ResponseEntity.ok(clientService.listTools());
    }

    @PostMapping("/tools/{toolName}/call")
    public ResponseEntity<?> call(@PathVariable String toolName,
                                  @RequestBody(required = false) Map<String, Object> arguments) {
        return ResponseEntity.ok(clientService.callTool(toolName, arguments));
    }

    @ExceptionHandler(ExternalMcpException.class)
    public ResponseEntity<?> handle(ExternalMcpException e) {
        return ResponseEntity.status(e.getStatus()).body(Map.of("error", e.getMessage()));
    }
}
