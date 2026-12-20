package com.interview.assistant.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class SecurityAuditService {

    private static final Logger log = LoggerFactory.getLogger(SecurityAuditService.class);

    private final AgentRunTraceService traceService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SecurityAuditService(AgentRunTraceService traceService) {
        this.traceService = traceService;
    }

    public void recordMcpToolCall(String principal,
                                  String toolName,
                                  boolean requiresApproval,
                                  boolean approved,
                                  String status,
                                  String message,
                                  JsonNode arguments,
                                  long latencyMs) {
        Map<String, Object> event = baseEvent("mcp_tool_call", principal, status);
        event.put("toolName", toolName);
        event.put("requiresApproval", requiresApproval);
        event.put("approved", approved);
        event.put("message", limit(message, 500));
        event.put("arguments", sanitizeArguments(arguments));
        write("mcp_tool_call", principal, event, status, message, latencyMs);
    }

    public void recordCodeRun(String principal,
                              String language,
                              String code,
                              String status,
                              int exitCode,
                              String message,
                              long latencyMs) {
        Map<String, Object> event = baseEvent("code_run", principal, status);
        event.put("language", language);
        event.put("codeLength", code != null ? code.length() : 0);
        event.put("codeSha256", sha256(code));
        event.put("exitCode", exitCode);
        event.put("message", limit(message, 500));
        write("code_run", principal, event, status, message, latencyMs);
    }

    private Map<String, Object> baseEvent(String type, String principal, String status) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", type);
        event.put("principal", principal != null ? principal : "unknown");
        event.put("status", status);
        event.put("createdAtEpochMs", System.currentTimeMillis());
        return event;
    }

    private void write(String phase,
                       String principal,
                       Map<String, Object> event,
                       String status,
                       String message,
                       long latencyMs) {
        String requestJson = toJson(event);
        log.info("SECURITY_AUDIT {}", requestJson);
        if (traceService != null) {
            traceService.record(
                    UUID.randomUUID().toString(),
                    "security-audit",
                    null,
                    "security_audit",
                    phase,
                    principal,
                    requestJson,
                    toJson(Map.of("status", status != null ? status : "unknown")),
                    status != null ? status : "unknown",
                    message,
                    Math.max(0, latencyMs)
            );
        }
    }

    private Map<String, Object> sanitizeArguments(JsonNode arguments) {
        Map<String, Object> safe = new LinkedHashMap<>();
        if (arguments == null || arguments.isMissingNode() || arguments.isNull() || !arguments.isObject()) {
            return safe;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = arguments.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            String key = field.getKey();
            JsonNode value = field.getValue();
            if ("code".equalsIgnoreCase(key)) {
                String code = value != null ? value.asText("") : "";
                safe.put("codeLength", code.length());
                safe.put("codeSha256", sha256(code));
            } else if (value != null && value.isValueNode()) {
                safe.put(key, limit(value.asText(""), 300));
            } else {
                safe.put(key, value != null ? value.getNodeType().name() : "NULL");
            }
        }
        return safe;
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((value != null ? value : "").getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : hash) {
                out.append(String.format("%02x", b));
            }
            return out.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private String limit(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) + "..." : value;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }
}
