package com.interview.assistant.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.entity.McpApprovalRequest;
import com.interview.assistant.repository.McpApprovalRequestRepository;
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
import java.util.function.LongSupplier;

/** MCP 高风险工具审批：绑定调用者、工具、参数摘要，审批后只能消费一次并在短时间后过期。 */
@Service
public class McpApprovalService {

    private static final long DEFAULT_TTL_MILLIS = 5 * 60_000L;
    private final McpAccessPolicyService accessPolicyService;
    private final McpApprovalRequestRepository repository;
    private final LongSupplier nowMillis;
    private final long ttlMillis;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public McpApprovalService(McpAccessPolicyService accessPolicyService,
                              McpApprovalRequestRepository repository) {
        this(accessPolicyService, repository, System::currentTimeMillis, DEFAULT_TTL_MILLIS);
    }

    McpApprovalService(McpAccessPolicyService accessPolicyService,
                       McpApprovalRequestRepository repository,
                       LongSupplier nowMillis,
                       long ttlMillis) {
        this.accessPolicyService = accessPolicyService;
        this.repository = repository;
        this.nowMillis = nowMillis;
        this.ttlMillis = Math.max(1_000L, ttlMillis);
    }

    public void authorize(String principal, String toolName, JsonNode arguments, String approvalId) {
        long now = nowMillis.getAsLong();
        if (approvalId == null || approvalId.isBlank()) {
            ApprovalView approval = createOrReuse(principal, toolName, arguments, now);
            throw required(approval);
        }
        McpApprovalRequest approval = repository.findById(approvalId.trim()).orElse(null);
        if (approval == null) {
            throw new McpAccessException(403, -32002, "MCP approval is invalid or expired");
        }
        if (approval.getConsumedAt() != null) {
            throw new McpAccessException(403, -32002, "MCP approval has already been used");
        }
        if (approval.getExpiresAt() <= now) {
            markExpired(approval);
            throw required(toView(approval));
        }
        if (!approval.getPrincipal().equals(principal)
                || !approval.getToolName().equals(toolName)
                || !approval.getArgumentsHash().equals(fingerprint(arguments))) {
            throw new McpAccessException(403, -32002, "MCP approval does not match this request");
        }
        if (!"APPROVED".equals(approval.getStatus())) {
            throw required(toView(approval));
        }
        int consumed = repository.consumeApproved(
                approval.getApprovalId(),
                principal != null ? principal : "unknown",
                toolName,
                approval.getArgumentsHash(),
                now
        );
        if (consumed != 1) {
            throw new McpAccessException(403, -32002, "MCP approval has already been used or expired");
        }
    }

    public Map<String, Object> approve(String approvalId, String staticApprovalToken) {
        accessPolicyService.requireApproval(true, staticApprovalToken);
        McpApprovalRequest approval = repository.findById(approvalId).orElse(null);
        if (approval == null) {
            throw new McpAccessException(404, -32002, "MCP approval request not found");
        }
        long now = nowMillis.getAsLong();
        if (approval.getConsumedAt() != null) {
            throw new McpAccessException(409, -32002, "MCP approval has already been used");
        }
        if (approval.getExpiresAt() <= now) {
            markExpired(approval);
            throw new McpAccessException(403, -32002, "MCP approval request has expired");
        }
        approval.setStatus("APPROVED");
        approval.setApprovedAt(now);
        repository.save(approval);
        return toMap(toView(approval));
    }

    public List<Map<String, Object>> pending() {
        long now = nowMillis.getAsLong();
        List<Map<String, Object>> result = new ArrayList<>();
        for (McpApprovalRequest approval : repository
                .findByStatusAndExpiresAtGreaterThanOrderByCreatedAtAsc("PENDING", now)) {
            result.add(toMap(toView(approval)));
        }
        return Collections.unmodifiableList(result);
    }

    private ApprovalView createOrReuse(String principal, String toolName, JsonNode arguments, long now) {
        String safePrincipal = principal != null ? principal : "unknown";
        String hash = fingerprint(arguments);
        ApprovalView existing = repository
                .findFirstByPrincipalAndToolNameAndArgumentsHashAndStatusAndExpiresAtGreaterThanOrderByCreatedAtAsc(
                        safePrincipal, toolName, hash, "PENDING", now)
                .map(this::toView)
                .orElse(null);
        if (existing != null) {
            return existing;
        }
        McpApprovalRequest approval = new McpApprovalRequest();
        approval.setApprovalId(UUID.randomUUID().toString());
        approval.setPrincipal(safePrincipal);
        approval.setToolName(toolName);
        approval.setArgumentsHash(hash);
        approval.setStatus("PENDING");
        approval.setCreatedAt(now);
        approval.setExpiresAt(now + ttlMillis);
        repository.save(approval);
        return toView(approval);
    }

    private void markExpired(McpApprovalRequest approval) {
        approval.setStatus("EXPIRED");
        repository.save(approval);
    }

    private McpAccessException required(ApprovalView approval) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("approvalId", approval.approvalId());
        data.put("toolName", approval.toolName());
        data.put("expiresAt", Instant.ofEpochMilli(approval.expiresAt()).toString());
        return new McpAccessException(403, -32002, "MCP tool approval is required", data);
    }

    private ApprovalView toView(McpApprovalRequest approval) {
        return new ApprovalView(
                approval.getApprovalId(),
                approval.getPrincipal(),
                approval.getToolName(),
                approval.getStatus(),
                approval.getExpiresAt(),
                approval.getApprovedAt(),
                approval.getConsumedAt()
        );
    }

    private Map<String, Object> toMap(ApprovalView approval) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("approvalId", approval.approvalId());
        out.put("principal", approval.principal());
        out.put("toolName", approval.toolName());
        out.put("status", approval.status());
        out.put("expiresAt", Instant.ofEpochMilli(approval.expiresAt()).toString());
        if (approval.approvedAt() != null) out.put("approvedAt", Instant.ofEpochMilli(approval.approvedAt()).toString());
        if (approval.consumedAt() != null) out.put("consumedAt", Instant.ofEpochMilli(approval.consumedAt()).toString());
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

    private record ApprovalView(String approvalId, String principal, String toolName, String status,
                                long expiresAt, Long approvedAt, Long consumedAt) {
    }
}
