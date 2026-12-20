package com.interview.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityAuditServiceTest {

    @Test
    void shouldAuditCodeRunWithoutPersistingRawCode() {
        CapturingTraceService traceService = new CapturingTraceService();
        SecurityAuditService auditService = new SecurityAuditService(traceService);

        auditService.recordCodeRun(
                "mcp-client",
                "python",
                "print('secret-token')",
                "ok",
                0,
                "done",
                12
        );

        String requestJson = traceService.requestJsons.get(0);
        assertTrue(requestJson.contains("\"codeLength\":21"));
        assertTrue(requestJson.contains("\"codeSha256\""));
        assertFalse(requestJson.contains("secret-token"));
        assertFalse(requestJson.contains("print("));
    }

    @Test
    void shouldSanitizeMcpCodeArguments() throws Exception {
        CapturingTraceService traceService = new CapturingTraceService();
        SecurityAuditService auditService = new SecurityAuditService(traceService);

        auditService.recordMcpToolCall(
                "mcp-client",
                "sspoffer_code_run",
                true,
                true,
                "ok",
                "executed",
                new ObjectMapper().readTree("""
                        {"language":"python","code":"print('secret-token')"}
                        """),
                7
        );

        String requestJson = traceService.requestJsons.get(0);
        assertTrue(requestJson.contains("\"toolName\":\"sspoffer_code_run\""));
        assertTrue(requestJson.contains("\"codeSha256\""));
        assertFalse(requestJson.contains("secret-token"));
        assertFalse(requestJson.contains("print("));
    }

    private static class CapturingTraceService extends AgentRunTraceService {
        private final List<String> requestJsons = new ArrayList<>();

        CapturingTraceService() {
            super(null);
        }

        @Override
        public void record(String traceId,
                           String surface,
                           String sessionId,
                           String agentName,
                           String phase,
                           String userMessage,
                           String requestJson,
                           String responseJson,
                           String status,
                           String errorMessage,
                           long latencyMs) {
            requestJsons.add(requestJson);
        }
    }
}
