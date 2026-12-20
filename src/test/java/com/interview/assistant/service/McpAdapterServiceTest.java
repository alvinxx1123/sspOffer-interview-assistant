package com.interview.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.model.McpJsonRpcRequest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class McpAdapterServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final McpAccessPolicyService accessPolicy = new McpAccessPolicyService(true, "secret", "approve", 60, System::currentTimeMillis);
    private final McpAdapterService service = new McpAdapterService(null, null, null, null,
            new McpApprovalService(accessPolicy, InMemoryMcpApprovalRepository.create()),
            new SecurityAuditService(null));

    @Test
    void shouldExposeStableToolContracts() throws Exception {
        McpJsonRpcRequest request = request("""
                {
                  "jsonrpc": "2.0",
                  "id": 1,
                  "method": "tools/list",
                  "params": {}
                }
                """);

        var response = service.handle(request, new McpAdapterService.CallContext("mcp-client", ""));

        assertNull(response.getError());
        Map<?, ?> result = (Map<?, ?>) response.getResult();
        List<?> tools = (List<?>) result.get("tools");
        assertEquals(6, tools.size());
        assertTrue(tools.stream().map(t -> (Map<?, ?>) t).anyMatch(t -> "sspoffer_interview_search".equals(t.get("name"))));
        Map<?, ?> codeTool = tools.stream()
                .map(t -> (Map<?, ?>) t)
                .filter(t -> "sspoffer_code_run".equals(t.get("name")))
                .findFirst()
                .orElseThrow();
        Map<?, ?> meta = (Map<?, ?>) codeTool.get("_meta");
        assertEquals(true, meta.get("sspoffer/requiresApproval"));
        assertFalse(objectMapper.writeValueAsString(response).contains("\"error\""));
    }

    @Test
    void shouldRejectSensitiveToolCallsWithoutApproval() throws Exception {
        McpJsonRpcRequest request = request("""
                {
                  "jsonrpc": "2.0",
                  "id": 2,
                  "method": "tools/call",
                  "params": {
                    "name": "sspoffer_code_run",
                    "arguments": {
                      "language": "java",
                      "code": "class Main {}"
                    }
                  }
                }
                """);

        McpAccessException error = assertThrows(
                McpAccessException.class,
                () -> service.handle(request, new McpAdapterService.CallContext("mcp-client", ""))
        );

        assertEquals(403, error.getHttpStatus());
        assertEquals(-32002, error.getJsonRpcCode());
        assertTrue(error.getData() instanceof Map<?, ?>);
        assertNotNull(((Map<?, ?>) error.getData()).get("approvalId"));
    }

    @Test
    void shouldReturnProtocolErrorForUnknownTool() throws Exception {
        McpJsonRpcRequest request = request("""
                {
                  "jsonrpc": "2.0",
                  "id": 3,
                  "method": "tools/call",
                  "params": {
                    "name": "missing_tool",
                    "arguments": {}
                  }
                }
                """);

        var response = service.handle(request, new McpAdapterService.CallContext("mcp-client", ""));

        assertNotNull(response.getError());
        assertEquals(-32602, response.getError().code());
        assertFalse(objectMapper.writeValueAsString(response).contains("\"result\""));
    }

    private McpJsonRpcRequest request(String json) throws Exception {
        return objectMapper.readValue(json, McpJsonRpcRequest.class);
    }
}
