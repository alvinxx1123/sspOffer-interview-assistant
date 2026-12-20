package com.interview.assistant.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** MCP 高风险工具审批：绑定调用者、工具、参数摘要，审批后只能消费一次并在短时间后过期。 */
@Service
public class McpApprovalService {

    private static final long DEFAULT_TTL_MILLIS = 5 * 60_000L;
    private final McpAccessPolicyService accessPolicyService;
    private final LongSupplier nowMillis;
    private final long ttlMillis;
    private final Map<String, Approval> approvals = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public McpApprovalService(McpAccessPolicyService accessPolicyService) {
        this(accessPolicyService, System::currentTimeMillis, DEFAULT_TTL_MILLIS);
    }

    McpApprovalService(McpAccessPolicyService accessPolicyService, LongSupplier nowMillis, long ttlMillis) {
        this.accessPolicyService = accessPolicyService;
        this.nowMillis = nowMillis;
        this.ttlMillis = Math.max(1_000L, ttlMillis);
    }

    public void authorize(String principal, String toolName, JsonNode arguments, String approvalId) {
        long now = nowMillis.getAsLong();
        if (approvalId == null || approvalId.isBlank()) {
            Approval approval = createOrReuse(principal, toolName, arguments, now);
            throw required(approval);
        }
        Approval approval = approvals.get(approvalId.trim());
        if (approval == null) {
            throw new McpAccessException(403, -32002, "MCP approval is invalid or expired");
        }
        synchronized (approval) {
            if (approval.consumedAt != null) {
                throw new McpAccessException(403, -32002, "MCP approval has already been used");
            }
            if (approval.expiresAt <= now) {
                approval.status = Status.EXPIRED;
                throw required(approval);
            }
            if (!approval.principal.equals(principal)
                    || !approval.toolName.equals(toolName)
                    || !approval.argumentsHash.equals(fingerprint(arguments))) {
                throw new McpAccessException(403, -32002, "MCP approval does not match this request");
            }
            if (approval.status != Status.APPROVED) {
                throw required(approval);
            }
            approval.consumedAt = now;
            approval.status = Status.CONSUMED;
        }
    }

    public Map<String, Object> approve(String approvalId, String staticApprovalToken) {
        accessPolicyService.requireApproval(true, staticApprovalToken);
        Approval approval = approvals.get(approvalId);
        if (approval == null) {
            throw new McpAccessException(404, -32002, "MCP approval request not found");
        }
        long now = nowMillis.getAsLong();
        synchronized (approval) {
            if (approval.consumedAt != null) {
                throw new McpAccessException(409, -32002, "MCP approval has already been used");
            }
            if (approval.expiresAt <= now) {
                approval.status = Status.EXPIRED;
                throw new McpAccessException(403, -32002, "MCP approval request has expired");
            }
            approval.status = Status.APPROVED;
            approval.approvedAt = now;
        }
        return view(approval);
    }

    public List<Map<String, Object>> pending() {
        List<Map<String, Object>> result = new ArrayList<>();
        long now = nowMillis.getAsLong();
        for (Approval approval : approvals.values()) {
            synchronized (approval) {
                if (approval.status == Status.PENDING && approval.expiresAt > now) {
                    result.add(view(approval));
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    private Approval createOrReuse(String principal, String toolName, JsonNode arguments, long now) {
        String hash = fingerprint(arguments);
        for (Approval existing : approvals.values()) {
            synchronized (existing) {
                if (existing.status == Status.PENDING
                        && existing.expiresAt > now
                        && existing.principal.equals(principal)
                        && existing.toolName.equals(toolName)
                        && existing.argumentsHash.equals(hash)) {
                    return existing;
                }
            }
        }
        Approval approval = new Approval();
        approval.id = UUID.randomUUID().toString();
        approval.principal = principal != null ? principal : "unknown";
        approval.toolName = toolName;
        approval.argumentsHash = hash;
        approval.expiresAt = now + ttlMillis;
        approvals.put(approval.id, approval);
        return approval;
    }

    private McpAccessException required(Approval approval) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("approvalId", approval.id);
        data.put("toolName", approval.toolName);
        data.put("expiresAt", Instant.ofEpochMilli(approval.expiresAt).toString());
        return new McpAccessException(403, -32002, "MCP tool approval is required", data);
    }

    private Map<String, Object> view(Approval approval) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("approvalId", approval.id);
        out.put("principal", approval.principal);
        out.put("toolName", approval.toolName);
        out.put("status", approval.status.name());
        out.put("expiresAt", Instant.ofEpochMilli(approval.expiresAt).toString());
        if (approval.approvedAt != null) out.put("approvedAt", Instant.ofEpochMilli(approval.approvedAt).toString());
        if (approval.consumedAt != null) out.put("consumedAt", Instant.ofEpochMilli(approval.consumedAt).toString());
        return out;
    }

    private String fingerprint(JsonNode arguments) {
        try {
            JsonNode safe = arguments != null ? arguments : objectMapper.createObjectNode();
            String canonical = canonical(safe);
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("无法计算 MCP 参数摘要", e);
        }
    }

    private String canonical(JsonNode node) {
        if (node == null || node.isNull()) return "null";
        if (node.isObject()) {
            List<String> names = new ArrayList<>();
            Iterator<String> iterator = node.fieldNames();
            while (iterator.hasNext()) names.add(iterator.next());
            Collections.sort(names);
            StringBuilder sb = new StringBuilder("{");
            for (String name : names) {
                sb.append(objectMapper.valueToTree(name).toString()).append(':')
                        .append(canonical(node.get(name))).append(',');
            }
            return sb.append('}').toString();
        }
        if (node.isArray()) {
            StringBuilder sb = new StringBuilder("[");
            for (JsonNode item : node) sb.append(canonical(item)).append(',');
            return sb.append(']').toString();
        }
        return node.toString();
    }

    private enum Status {
        PENDING, APPROVED, CONSUMED, EXPIRED
    }

    private static class Approval {
        private String id;
        private String principal;
        private String toolName;
        private String argumentsHash;
        private long expiresAt;
        private Long approvedAt;
        private Long consumedAt;
        private Status status = Status.PENDING;
    }
}
