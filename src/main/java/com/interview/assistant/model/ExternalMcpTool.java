package com.interview.assistant.model;

import java.util.Map;

public record ExternalMcpTool(String name, String title, String description, Map<String, Object> inputSchema) {
}
