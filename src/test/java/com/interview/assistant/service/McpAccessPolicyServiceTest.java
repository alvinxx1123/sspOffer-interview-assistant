package com.interview.assistant.service;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class McpAccessPolicyServiceTest {

    @Test
    void shouldAuthenticateBearerTokenAndRateLimitPerMinute() {
        AtomicLong now = new AtomicLong(0L);
        McpAccessPolicyService service = new McpAccessPolicyService(true, "secret", "approve", 2, now::get);

        String principal = service.authenticate("Bearer secret", null);

        assertEquals("mcp-client", principal);
        service.checkRateLimit(principal);
        service.checkRateLimit(principal);
        McpAccessException error = assertThrows(McpAccessException.class, () -> service.checkRateLimit(principal));
        assertEquals(429, error.getHttpStatus());
        assertEquals(-32029, error.getJsonRpcCode());

        now.set(60_000L);
        assertDoesNotThrow(() -> service.checkRateLimit(principal));
    }

    @Test
    void shouldRejectMissingOrWrongAuthentication() {
        McpAccessPolicyService service = new McpAccessPolicyService(true, "secret", "approve", 60, System::currentTimeMillis);

        assertThrows(McpAccessException.class, () -> service.authenticate(null, null));
        assertThrows(McpAccessException.class, () -> service.authenticate("Bearer nope", null));
        assertDoesNotThrow(() -> service.authenticate(null, "secret"));
    }

    @Test
    void shouldAuthenticateConfiguredClientIdentities() {
        McpAccessPolicyService service = new McpAccessPolicyService(true, "secret", "approve", 60,
                "client-a=token-a,client-b=token-b", System::currentTimeMillis);

        assertEquals("client-a", service.authenticate("Bearer token-a", null));
        assertEquals("client-b", service.authenticate(null, "token-b"));
        assertEquals("mcp-client", service.authenticate("Bearer secret", null));
        assertThrows(McpAccessException.class, () -> service.authenticate("Bearer wrong", null));
    }

    @Test
    void shouldRequireApprovalForSensitiveTools() {
        McpAccessPolicyService service = new McpAccessPolicyService(true, "secret", "approve", 60, System::currentTimeMillis);

        assertDoesNotThrow(() -> service.requireApproval(false, ""));
        assertDoesNotThrow(() -> service.requireApproval(true, "approve"));
        McpAccessException error = assertThrows(McpAccessException.class, () -> service.requireApproval(true, ""));
        assertEquals(403, error.getHttpStatus());
        assertEquals(-32002, error.getJsonRpcCode());
    }
}
