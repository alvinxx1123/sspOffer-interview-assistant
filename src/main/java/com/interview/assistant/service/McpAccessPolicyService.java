package com.interview.assistant.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

@Service
public class McpAccessPolicyService {

    private final boolean enabled;
    private final String apiToken;
    private final String approvalToken;
    private final int requestsPerMinute;
    private final LongSupplier nowMillis;
    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    @Autowired
    public McpAccessPolicyService(@Value("${app.mcp.enabled:true}") boolean enabled,
                                  @Value("${app.mcp.api-token:}") String apiToken,
                                  @Value("${app.mcp.approval-token:}") String approvalToken,
                                  @Value("${app.mcp.rate-limit.requests-per-minute:60}") int requestsPerMinute) {
        this(enabled, apiToken, approvalToken, requestsPerMinute, System::currentTimeMillis);
    }

    McpAccessPolicyService(boolean enabled,
                           String apiToken,
                           String approvalToken,
                           int requestsPerMinute,
                           LongSupplier nowMillis) {
        this.enabled = enabled;
        this.apiToken = clean(apiToken);
        this.approvalToken = clean(approvalToken);
        this.requestsPerMinute = Math.max(1, requestsPerMinute);
        this.nowMillis = nowMillis;
    }

    public String authenticate(String authorizationHeader, String tokenHeader) {
        if (!enabled) {
            throw new McpAccessException(404, -32004, "MCP adapter is disabled");
        }
        if (apiToken.isBlank()) {
            throw new McpAccessException(503, -32003, "MCP api token is not configured");
        }
        String supplied = bearerToken(authorizationHeader);
        if (supplied.isBlank()) {
            supplied = clean(tokenHeader);
        }
        if (!constantTimeEquals(apiToken, supplied)) {
            throw new McpAccessException(401, -32001, "MCP authentication failed");
        }
        return "mcp-client";
    }

    public void checkRateLimit(String principal) {
        String key = principal != null && !principal.isBlank() ? principal : "anonymous";
        long window = nowMillis.getAsLong() / 60_000L;
        WindowCounter counter = counters.computeIfAbsent(key, ignored -> new WindowCounter());
        if (!counter.tryAcquire(window, requestsPerMinute)) {
            throw new McpAccessException(429, -32029, "MCP rate limit exceeded");
        }
    }

    public void requireApproval(boolean requiresApproval, String suppliedApprovalToken) {
        if (!requiresApproval) {
            return;
        }
        if (approvalToken.isBlank()) {
            throw new McpAccessException(403, -32002, "MCP approval token is not configured for this tool");
        }
        if (!constantTimeEquals(approvalToken, clean(suppliedApprovalToken))) {
            throw new McpAccessException(403, -32002, "MCP tool approval is required");
        }
    }

    private String bearerToken(String authorizationHeader) {
        String value = clean(authorizationHeader);
        if (value.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return value.substring(7).trim();
        }
        return "";
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean constantTimeEquals(String expected, String supplied) {
        if (expected == null || supplied == null) {
            return false;
        }
        byte[] a = expected.getBytes(StandardCharsets.UTF_8);
        byte[] b = supplied.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }

    private static class WindowCounter {
        private long window = -1L;
        private int count = 0;

        synchronized boolean tryAcquire(long currentWindow, int limit) {
            if (window != currentWindow) {
                window = currentWindow;
                count = 0;
            }
            if (count >= limit) {
                return false;
            }
            count++;
            return true;
        }
    }
}
