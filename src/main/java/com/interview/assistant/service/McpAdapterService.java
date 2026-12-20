package com.interview.assistant.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.capability.AlgorithmCapability;
import com.interview.assistant.capability.CodeExecutionCapability;
import com.interview.assistant.capability.InterviewInsightsCapability;
import com.interview.assistant.capability.InterviewSearchCapability;
import com.interview.assistant.model.AgentToolResult;
import com.interview.assistant.model.McpJsonRpcRequest;
import com.interview.assistant.model.McpJsonRpcResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Service
public class McpAdapterService {

    public static final String PROTOCOL_VERSION = "2025-06-18";

    private final McpApprovalService approvalService;
    private final SecurityAuditService securityAuditService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<StableTool> tools;
    private final Map<String, StableTool> toolsByName;

    public McpAdapterService(InterviewSearchCapability interviewSearchCapability,
                             InterviewInsightsCapability interviewInsightsCapability,
                             AlgorithmCapability algorithmCapability,
                             CodeExecutionCapability codeExecutionCapability,
                             McpApprovalService approvalService,
                             SecurityAuditService securityAuditService) {
        this.approvalService = approvalService;
        this.securityAuditService = securityAuditService;
        this.tools = List.of(
                new StableTool(
                        "sspoffer_interview_search",
                        "Search Interview Experiences",
                        "Search stored interview-experience snippets by query, company, and department.",
                        objectSchema(Map.of(
                                "query", stringProperty("Search query. Optional when company or department is provided."),
                                "company", stringProperty("Company name filter."),
                                "department", stringProperty("Department or role filter."),
                                "maxResults", integerProperty("Maximum snippets to return, 1 to 20.")
                        ), List.of()),
                        agentToolResultSchema(),
                        true,
                        false,
                        args -> interviewSearchCapability.search(
                                stringArg(args, "query", ""),
                                stringArg(args, "company", ""),
                                stringArg(args, "department", ""),
                                intArg(args, "maxResults", 5, 1, 20)
                        )
                ),
                new StableTool(
                        "sspoffer_interview_hot_topics",
                        "Interview Hot Topics",
                        "Summarize frequent interview topics from stored experiences.",
                        objectSchema(Map.of(
                                "company", stringProperty("Company name filter."),
                                "department", stringProperty("Department or role filter."),
                                "topN", integerProperty("Number of topics to return, 5 to 30.")
                        ), List.of()),
                        agentToolResultSchema(),
                        true,
                        false,
                        args -> interviewInsightsCapability.hotTopics(
                                stringArg(args, "company", ""),
                                stringArg(args, "department", ""),
                                intArg(args, "topN", 12, 5, 30)
                        )
                ),
                new StableTool(
                        "sspoffer_algorithm_list",
                        "List Algorithm Questions",
                        "List local algorithm questions or return one random question when difficulty is empty.",
                        objectSchema(Map.of(
                                "difficulty", stringProperty("Optional difficulty: easy, medium, or hard.")
                        ), List.of()),
                        agentToolResultSchema(),
                        true,
                        false,
                        args -> algorithmCapability.list(stringArg(args, "difficulty", ""))
                ),
                new StableTool(
                        "sspoffer_algorithm_find_by_title",
                        "Find Algorithm Question By Title",
                        "Find an algorithm question by title or keyword, returning local IDE or external problem links.",
                        objectSchema(Map.of(
                                "title", stringProperty("Question title or keyword.")
                        ), List.of("title")),
                        agentToolResultSchema(),
                        true,
                        false,
                        args -> algorithmCapability.findByTitle(requiredString(args, "title"))
                ),
                new StableTool(
                        "sspoffer_algorithm_get_by_id",
                        "Get Algorithm Question By ID",
                        "Get one local algorithm question by numeric ID.",
                        objectSchema(Map.of(
                                "questionId", integerProperty("Local algorithm question ID.")
                        ), List.of("questionId")),
                        agentToolResultSchema(),
                        true,
                        false,
                        args -> algorithmCapability.getById(requiredLong(args, "questionId"))
                ),
                new StableTool(
                        "sspoffer_code_run",
                        "Run Code",
                        "Run supplied source code through the configured code execution backend. Requires approval.",
                        objectSchema(Map.of(
                                "language", stringProperty("Language: java, python, go, javascript, cpp."),
                                "code", stringProperty("Complete source code to execute.")
                        ), List.of("language", "code")),
                        agentToolResultSchema(),
                        false,
                        true,
                        args -> codeExecutionCapability.runApproved(requiredString(args, "language"), requiredString(args, "code"))
                )
        );
        Map<String, StableTool> byName = new LinkedHashMap<>();
        for (StableTool tool : tools) {
            byName.put(tool.name(), tool);
        }
        this.toolsByName = Map.copyOf(byName);
    }

    public McpJsonRpcResponse handle(McpJsonRpcRequest request, CallContext context) {
        if (request == null || request.getId() == null || !"2.0".equals(request.getJsonrpc())
                || request.getMethod() == null || request.getMethod().isBlank()) {
            return McpJsonRpcResponse.error(request != null ? request.getId() : null, -32600, "Invalid MCP JSON-RPC request");
        }
        return switch (request.getMethod()) {
            case "initialize" -> McpJsonRpcResponse.result(request.getId(), initializeResult());
            case "tools/list" -> McpJsonRpcResponse.result(request.getId(), toolsListResult());
            case "tools/call" -> callTool(request, context);
            default -> McpJsonRpcResponse.error(request.getId(), -32601, "Unknown MCP method: " + request.getMethod());
        };
    }

    public List<String> toolNames() {
        return tools.stream().map(StableTool::name).toList();
    }

    public boolean hasTool(String name) {
        return toolsByName.containsKey(name);
    }

    public boolean toolRequiresApproval(String name) {
        StableTool tool = toolsByName.get(name);
        return tool != null && tool.requiresApproval();
    }

    private Map<String, Object> initializeResult() {
        return Map.of(
                "protocolVersion", PROTOCOL_VERSION,
                "serverInfo", Map.of(
                        "name", "sspoffer-interview-assistant",
                        "version", "1.0.0"
                ),
                "capabilities", Map.of(
                        "tools", Map.of("listChanged", false)
                )
        );
    }

    private Map<String, Object> toolsListResult() {
        return Map.of("tools", tools.stream().map(StableTool::toProtocol).toList());
    }

    private McpJsonRpcResponse callTool(McpJsonRpcRequest request, CallContext context) {
        long startedAt = System.currentTimeMillis();
        JsonNode params = request.getParams();
        String name = stringArg(params, "name", "");
        StableTool tool = toolsByName.get(name);
        if (tool == null) {
            auditToolCall(context, name, false, false, "error", "Unknown tool: " + name, params, startedAt);
            return McpJsonRpcResponse.error(request.getId(), -32602, "Unknown tool: " + name);
        }
        JsonNode args = params != null ? params.path("arguments") : null;
        boolean approved = false;
        try {
            if (tool.requiresApproval()) {
                approvalService.authorize(context != null ? context.principal() : "unknown",
                        name, args, context != null ? context.approvalToken() : "");
            }
            approved = true;
            AgentToolResult result = tool.invoke(args);
            auditToolCall(context, name, tool.requiresApproval(), approved, result.getStatus(), result.getMessage(), args, startedAt);
            return McpJsonRpcResponse.result(request.getId(), toolResult(result));
        } catch (McpAccessException e) {
            auditToolCall(context, name, tool.requiresApproval(), false, "denied", e.getMessage(), args, startedAt);
            throw e;
        } catch (IllegalArgumentException e) {
            auditToolCall(context, name, tool.requiresApproval(), approved, "error", e.getMessage(), args, startedAt);
            return McpJsonRpcResponse.error(request.getId(), -32602, e.getMessage());
        } catch (Exception e) {
            AgentToolResult result = AgentToolResult.error("mcp_tool", e.getMessage() != null ? e.getMessage() : "Tool execution failed");
            auditToolCall(context, name, tool.requiresApproval(), approved, "error", result.getMessage(), args, startedAt);
            return McpJsonRpcResponse.result(request.getId(), toolResult(result));
        }
    }

    private void auditToolCall(CallContext context,
                               String toolName,
                               boolean requiresApproval,
                               boolean approved,
                               String status,
                               String message,
                               JsonNode arguments,
                               long startedAt) {
        if (securityAuditService == null) {
            return;
        }
        securityAuditService.recordMcpToolCall(
                context != null ? context.principal() : "unknown",
                toolName,
                requiresApproval,
                approved,
                status,
                message,
                arguments,
                System.currentTimeMillis() - startedAt
        );
    }

    private Map<String, Object> toolResult(AgentToolResult result) {
        Map<String, Object> structured = objectMapper.convertValue(result, new TypeReference<>() {});
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("content", List.of(Map.of(
                "type", "text",
                "text", result.toJson(objectMapper)
        )));
        out.put("structuredContent", structured);
        out.put("isError", !"ok".equalsIgnoreCase(result.getStatus()));
        return out;
    }

    private static String requiredString(JsonNode node, String field) {
        String value = stringArg(node, field, "");
        if (value.isBlank()) {
            throw new IllegalArgumentException("Missing required argument: " + field);
        }
        return value;
    }

    private static long requiredLong(JsonNode node, String field) {
        if (node == null || !node.has(field) || !node.get(field).canConvertToLong()) {
            throw new IllegalArgumentException("Missing required argument: " + field);
        }
        return node.get(field).asLong();
    }

    private static String stringArg(JsonNode node, String field, String fallback) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return fallback;
        }
        return node.get(field).asText(fallback).trim();
    }

    private static int intArg(JsonNode node, String field, int fallback, int min, int max) {
        int value = node != null && node.has(field) && node.get(field).canConvertToInt()
                ? node.get(field).asInt()
                : fallback;
        return Math.max(min, Math.min(max, value));
    }

    private static Map<String, Object> objectSchema(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required != null ? required : List.of());
        schema.put("additionalProperties", false);
        return schema;
    }

    private static Map<String, Object> stringProperty(String description) {
        return Map.of("type", "string", "description", description);
    }

    private static Map<String, Object> integerProperty(String description) {
        return Map.of("type", "integer", "description", description);
    }

    private static Map<String, Object> agentToolResultSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("type", stringProperty("Stable result type."));
        properties.put("status", stringProperty("ok or error."));
        properties.put("message", stringProperty("Human-readable summary."));
        properties.put("title", stringProperty("Optional result title."));
        properties.put("text", stringProperty("Optional result body."));
        properties.put("links", Map.of("type", "array"));
        properties.put("items", Map.of("type", "array"));
        properties.put("data", Map.of("type", "object"));
        return objectSchema(properties, List.of("type", "status", "message"));
    }

    public record CallContext(String principal, String approvalToken) {}

    private record StableTool(String name,
                              String title,
                              String description,
                              Map<String, Object> inputSchema,
                              Map<String, Object> outputSchema,
                              boolean readOnly,
                              boolean requiresApproval,
                              Function<JsonNode, AgentToolResult> caller) {

        AgentToolResult invoke(JsonNode args) {
            return caller.apply(args);
        }

        Map<String, Object> toProtocol() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("name", name);
            out.put("title", title);
            out.put("description", description);
            out.put("inputSchema", inputSchema);
            out.put("outputSchema", outputSchema);
            out.put("annotations", Map.of(
                    "readOnlyHint", readOnly,
                    "destructiveHint", false,
                    "idempotentHint", readOnly,
                    "openWorldHint", !readOnly
            ));
            out.put("_meta", Map.of(
                    "sspoffer/requiresApproval", requiresApproval
            ));
            return out;
        }
    }
}
