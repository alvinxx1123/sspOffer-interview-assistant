package com.interview.assistant.repository;

import com.interview.assistant.entity.McpApprovalRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface McpApprovalRequestRepository extends JpaRepository<McpApprovalRequest, String> {

    Optional<McpApprovalRequest> findFirstByPrincipalAndToolNameAndArgumentsHashAndStatusAndExpiresAtGreaterThanOrderByCreatedAtAsc(
            String principal, String toolName, String argumentsHash, String status, long now);

    List<McpApprovalRequest> findByStatusAndExpiresAtGreaterThanOrderByCreatedAtAsc(String status, long now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("""
            update McpApprovalRequest r
               set r.status = 'CONSUMED', r.consumedAt = :now
             where r.approvalId = :approvalId
               and r.status = 'APPROVED'
               and r.expiresAt > :now
               and r.principal = :principal
               and r.toolName = :toolName
               and r.argumentsHash = :argumentsHash
            """)
    int consumeApproved(@Param("approvalId") String approvalId,
                        @Param("principal") String principal,
                        @Param("toolName") String toolName,
                        @Param("argumentsHash") String argumentsHash,
                        @Param("now") long now);
}
