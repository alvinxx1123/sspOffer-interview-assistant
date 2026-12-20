package com.interview.assistant.service;

import com.interview.assistant.entity.AgentRunTrace;
import com.interview.assistant.repository.AgentRunTraceReader;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentEvalHarnessServiceTest {

    private static final double MIN_AGENT_PASS_RATE = 0.95;
    private static final double MIN_MCP_CONTRACT_PASS_RATE = 1.00;

    @Test
    void shouldMeetAgentAndMcpQualityGates() {
        AgentRunTrace algorithm = trace("chat-with-tools", "algorithm_direct", "ok",
                null,
                "{\"type\":\"algorithm_question\",\"status\":\"ok\",\"links\":[]}");
        AgentRunTrace chat = trace("chat-session", "generate_reply", "ok",
                "{\"contextBudgetChars\":12000,\"keptMemoryMessages\":2,\"droppedMemoryMessages\":1,\"retrievalSnippets\":[\"Redis 双写失败片段\"]}",
                "{\"reply\":\"继续追问\"}");
        AgentRunTraceReader repo = () -> List.of(algorithm, chat);

        var report = harness(repo).runLatestTraceEvals();
        String details = report.getResults().stream()
                .map(r -> r.getName() + "=" + r.getStatus() + ":" + r.getMessage())
                .toList()
                .toString();
        double agentPassRate = rate(report.getPassed(), report.getPassed() + report.getFailed());
        var mcpCaseResults = report.getResults().stream()
                .filter(result -> "regression_mcp_tool_call".equals(result.getName()))
                .findFirst()
                .orElseThrow()
                .getCaseResults();
        long mcpPassed = mcpCaseResults.stream()
                .filter(result -> "pass".equals(result.getStatus()))
                .count();
        double mcpContractPassRate = rate(mcpPassed, mcpCaseResults.size());

        System.out.println("[AGENT EVAL SUMMARY] passed=%d/%d passRate=%.3f threshold=%.3f"
                .formatted(report.getPassed(), report.getPassed() + report.getFailed(), agentPassRate, MIN_AGENT_PASS_RATE));
        System.out.println("[MCP CONTRACT SUMMARY] passed=%d/%d passRate=%.3f threshold=%.3f"
                .formatted(mcpPassed, mcpCaseResults.size(), mcpContractPassRate, MIN_MCP_CONTRACT_PASS_RATE));

        assertEquals(11, report.getTotal(), details);
        assertTrue(agentPassRate >= MIN_AGENT_PASS_RATE,
                "Agent eval pass rate %.3f < %.3f: %s".formatted(agentPassRate, MIN_AGENT_PASS_RATE, details));
        assertEquals(8, mcpCaseResults.size(), "MCP contract case inventory changed");
        assertTrue(mcpContractPassRate >= MIN_MCP_CONTRACT_PASS_RATE,
                "MCP contract pass rate %.3f < %.3f: %s"
                        .formatted(mcpContractPassRate, MIN_MCP_CONTRACT_PASS_RATE, mcpCaseResults));
        assertTrue(report.getResults().stream().anyMatch(r ->
                "regression_cases_loaded".equals(r.getName()) && r.getSampleSize() == 64));
        assertTrue(report.getResults().stream().anyMatch(r ->
                "golden_response_rubrics".equals(r.getName())
                        && "not_run".equals(r.getStatus())
                        && r.getSampleSize() == 24
                        && r.getSemanticScore() == null
                        && r.getCaseResults().stream().allMatch(c -> "not_run".equals(c.getStatus()))
                        && r.getRagSnippets().isEmpty()));
        assertTrue(report.getResults().stream().anyMatch(r ->
                "regression_mcp_tool_call".equals(r.getName()) && "pass".equals(r.getStatus())));
        assertTrue(report.getResults().stream().anyMatch(r ->
                "context_budget_metadata".equals(r.getName()) && r.getRagSnippets().contains("Redis 双写失败片段")));
    }

    private AgentEvalHarnessService harness(AgentRunTraceReader repo) {
        McpAccessPolicyService access = new McpAccessPolicyService(true, "secret", "approve", 60, System::currentTimeMillis);
        McpAdapterService mcpAdapterService = new McpAdapterService(null, null, null, null,
                new McpApprovalService(access, InMemoryMcpApprovalRepository.create()),
                new SecurityAuditService(null));
        return new AgentEvalHarnessService(
                repo,
                new SkillActivationService(new SkillPackService(new SkillRegistryService())),
                new InterviewIntentService(),
                new InterviewFlowPolicyService(),
                mcpAdapterService
        );
    }

    private double rate(long passed, long total) {
        return total == 0 ? 0.0 : (double) passed / (double) total;
    }

    private AgentRunTrace trace(String surface, String phase, String status, String requestJson, String responseJson) {
        AgentRunTrace trace = new AgentRunTrace();
        trace.setTraceId("trace-1");
        trace.setSurface(surface);
        trace.setPhase(phase);
        trace.setStatus(status);
        trace.setRequestJson(requestJson);
        trace.setResponseJson(responseJson);
        return trace;
    }
}
