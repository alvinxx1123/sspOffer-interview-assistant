package com.interview.assistant.service;

import com.interview.assistant.model.ExternalMcpTool;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 通过官方 MCP Java SDK 访问配置的外部 MCP Server。默认关闭。 */
@Service
public class ExternalMcpClientService {

    private final boolean enabled;
    private final String serverUrl;
    private final String endpoint;
    private final String authToken;
    private final int requestTimeoutSeconds;

    public ExternalMcpClientService(
            @Value("${app.external-mcp.enabled:false}") boolean enabled,
            @Value("${app.external-mcp.server-url:}") String serverUrl,
            @Value("${app.external-mcp.endpoint:/mcp}") String endpoint,
            @Value("${app.external-mcp.auth-token:}") String authToken,
            @Value("${app.external-mcp.request-timeout-seconds:20}") int requestTimeoutSeconds) {
        this.enabled = enabled;
        this.serverUrl = serverUrl != null ? serverUrl.trim() : "";
        this.endpoint = endpoint != null && !endpoint.isBlank() ? endpoint.trim() : "/mcp";
        this.authToken = authToken != null ? authToken.trim() : "";
        this.requestTimeoutSeconds = Math.max(1, Math.min(requestTimeoutSeconds, 120));
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String serverUrl() {
        return serverUrl;
    }

    public String endpoint() {
        return endpoint;
    }

    public List<ExternalMcpTool> listTools() {
        try (McpSyncClient client = connect()) {
            client.initialize();
            List<ExternalMcpTool> result = new ArrayList<>();
            String cursor = null;
            do {
                McpSchema.ListToolsResult page = client.listTools(cursor);
                if (page.tools() != null) {
                    for (McpSchema.Tool tool : page.tools()) {
                        result.add(new ExternalMcpTool(tool.name(), tool.title(), tool.description(), tool.inputSchema()));
                    }
                }
                cursor = page.nextCursor();
            } while (cursor != null);
            return result;
        } catch (ExternalMcpException e) {
            throw e;
        } catch (Exception e) {
            throw new ExternalMcpException(502, "外部 MCP 工具列表获取失败: " + message(e), e);
        }
    }

    public Map<String, Object> callTool(String toolName, Map<String, Object> arguments) {
        if (toolName == null || toolName.isBlank()) {
            throw new ExternalMcpException(400, "外部 MCP 工具名不能为空");
        }
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        try (McpSyncClient client = connect()) {
            client.initialize();
            McpSchema.CallToolResult result = client.callTool(
                    McpSchema.CallToolRequest.builder(toolName).arguments(args).build());
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("isError", Boolean.TRUE.equals(result.isError()));
            out.put("content", content(result.content()));
            out.put("structuredContent", result.structuredContent());
            return out;
        } catch (ExternalMcpException e) {
            throw e;
        } catch (Exception e) {
            throw new ExternalMcpException(502, "外部 MCP 工具调用失败: " + message(e), e);
        }
    }

    private McpSyncClient connect() {
        if (!enabled) {
            throw new ExternalMcpException(400, "外部 MCP 客户端未启用");
        }
        if (serverUrl.isBlank()) {
            throw new ExternalMcpException(400, "外部 MCP server-url 未配置");
        }
        try {
            HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport
                    .builder(serverUrl)
                    .endpoint(endpoint)
                    .connectTimeout(Duration.ofSeconds(requestTimeoutSeconds))
                    .httpRequestCustomizer((builder, method, uri, body, context) -> {
                        if (!authToken.isBlank()) {
                            builder.header("Authorization", "Bearer " + authToken);
                        }
                    })
                    .build();
            return McpClient.sync(transport)
                    .requestTimeout(Duration.ofSeconds(requestTimeoutSeconds))
                    .build();
        } catch (Exception e) {
            throw new ExternalMcpException(502, "外部 MCP 客户端初始化失败: " + message(e), e);
        }
    }

    private List<Map<String, Object>> content(List<McpSchema.Content> content) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (content == null) return result;
        for (McpSchema.Content item : content) {
            if (item instanceof McpSchema.TextContent text) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("type", "text");
                one.put("text", text.text());
                result.add(one);
            } else {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("type", item.type());
                one.put("value", item.toString());
                result.add(one);
            }
        }
        return result;
    }

    private String message(Exception e) {
        return e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.getClass().getSimpleName();
    }
}
