package com.interview.assistant.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class McpApprovalServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void approvalShouldBeBoundToRequestAndConsumedOnce() throws Exception {
        AtomicLong now = new AtomicLong(100_000L);
        McpAccessPolicyService access = new McpAccessPolicyService(true, "secret", "approve", 60, now::get);
        McpApprovalService service = new McpApprovalService(access, InMemoryMcpApprovalRepository.create(), now::get, 300_000L);
        JsonNode arguments = objectMapper.readTree("{\"language\":\"java\",\"code\":\"class Main {}\"}");

        McpAccessException pending = assertThrows(McpAccessException.class,
                () -> service.authorize("client-a", "sspoffer_code_run", arguments, ""));
        assertNotNull(pending.getData());
        String approvalId = String.valueOf(((Map<?, ?>) pending.getData()).get("approvalId"));

        assertThrows(McpAccessException.class,
                () -> service.authorize("client-a", "sspoffer_code_run", arguments, approvalId));
        assertThrows(McpAccessException.class, () -> service.approve(approvalId, "wrong-token"));
        assertDoesNotThrow(() -> service.approve(approvalId, "approve"));

        JsonNode different = objectMapper.readTree("{\"language\":\"python\",\"code\":\"print(1)\"}");
        assertThrows(McpAccessException.class,
                () -> service.authorize("client-a", "sspoffer_code_run", different, approvalId));
        assertDoesNotThrow(() -> service.authorize("client-a", "sspoffer_code_run", arguments, approvalId));
        assertThrows(McpAccessException.class,
                () -> service.authorize("client-a", "sspoffer_code_run", arguments, approvalId));
    }

    @Test
    void approvalShouldExpire() throws Exception {
        AtomicLong now = new AtomicLong(100_000L);
        McpAccessPolicyService access = new McpAccessPolicyService(true, "secret", "approve", 60, now::get);
        McpApprovalService service = new McpApprovalService(access, InMemoryMcpApprovalRepository.create(), now::get, 1_000L);
        JsonNode arguments = objectMapper.readTree("{}");

        McpAccessException pending = assertThrows(McpAccessException.class,
                () -> service.authorize("client-a", "sspoffer_code_run", arguments, ""));
        String approvalId = String.valueOf(((Map<?, ?>) pending.getData()).get("approvalId"));
        service.approve(approvalId, "approve");
        now.addAndGet(2_000L);

        assertThrows(McpAccessException.class,
                () -> service.authorize("client-a", "sspoffer_code_run", arguments, approvalId));
    }
}
