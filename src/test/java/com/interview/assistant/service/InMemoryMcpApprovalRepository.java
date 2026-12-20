package com.interview.assistant.service;

import com.interview.assistant.entity.McpApprovalRequest;
import com.interview.assistant.repository.McpApprovalRequestRepository;

import java.lang.reflect.Proxy;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

final class InMemoryMcpApprovalRepository {

    private InMemoryMcpApprovalRepository() {
    }

    static McpApprovalRequestRepository create() {
        Map<String, McpApprovalRequest> store = new ConcurrentHashMap<>();
        return (McpApprovalRequestRepository) Proxy.newProxyInstance(
                McpApprovalRequestRepository.class.getClassLoader(),
                new Class<?>[]{McpApprovalRequestRepository.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "save" -> {
                        McpApprovalRequest approval = (McpApprovalRequest) args[0];
                        store.put(approval.getApprovalId(), approval);
                        yield approval;
                    }
                    case "findById" -> Optional.ofNullable(store.get((String) args[0]));
                    case "findFirstByPrincipalAndToolNameAndArgumentsHashAndStatusAndExpiresAtGreaterThanOrderByCreatedAtAsc" -> {
                        String principal = (String) args[0];
                        String toolName = (String) args[1];
                        String hash = (String) args[2];
                        String status = (String) args[3];
                        long now = (Long) args[4];
                        yield store.values().stream()
                                .filter(a -> a.getPrincipal().equals(principal))
                                .filter(a -> a.getToolName().equals(toolName))
                                .filter(a -> a.getArgumentsHash().equals(hash))
                                .filter(a -> a.getStatus().equals(status))
                                .filter(a -> a.getExpiresAt() > now)
                                .sorted(Comparator.comparingLong(McpApprovalRequest::getCreatedAt))
                                .findFirst();
                    }
                    case "findByStatusAndExpiresAtGreaterThanOrderByCreatedAtAsc" -> {
                        String status = (String) args[0];
                        long now = (Long) args[1];
                        yield store.values().stream()
                                .filter(a -> a.getStatus().equals(status))
                                .filter(a -> a.getExpiresAt() > now)
                                .sorted(Comparator.comparingLong(McpApprovalRequest::getCreatedAt))
                                .collect(Collectors.toList());
                    }
                    case "consumeApproved" -> {
                        String approvalId = (String) args[0];
                        String principal = (String) args[1];
                        String toolName = (String) args[2];
                        String hash = (String) args[3];
                        long now = (Long) args[4];
                        McpApprovalRequest approval = store.get(approvalId);
                        if (approval != null && "APPROVED".equals(approval.getStatus())
                                && approval.getExpiresAt() > now
                                && approval.getPrincipal().equals(principal)
                                && approval.getToolName().equals(toolName)
                                && approval.getArgumentsHash().equals(hash)) {
                            approval.setStatus("CONSUMED");
                            approval.setConsumedAt(now);
                            yield 1;
                        }
                        yield 0;
                    }
                    case "toString" -> "InMemoryMcpApprovalRepository";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException("Unexpected repository method: " + method.getName());
                });
    }
}
