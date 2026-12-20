package com.interview.assistant.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stable tool-output contract shared by LangChain4j tools and the HTTP API.
 * LLMs may receive this as JSON, while the frontend can render links/items
 * without trusting model-produced HTML or Markdown.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AgentToolResult {

    private String type;
    private String status;
    private String message;
    private String title;
    private String text;
    private List<Link> links = new ArrayList<>();
    private List<Map<String, Object>> items = new ArrayList<>();
    private Map<String, Object> data = new LinkedHashMap<>();

    public AgentToolResult() {}

    public static AgentToolResult ok(String type, String message) {
        AgentToolResult result = new AgentToolResult();
        result.setType(type);
        result.setStatus("ok");
        result.setMessage(message);
        return result;
    }

    public static AgentToolResult error(String type, String message) {
        AgentToolResult result = new AgentToolResult();
        result.setType(type);
        result.setStatus("error");
        result.setMessage(message);
        return result;
    }

    public AgentToolResult withTitle(String title) {
        this.title = title;
        return this;
    }

    public AgentToolResult withText(String text) {
        this.text = text;
        return this;
    }

    public AgentToolResult addLink(String label, String url, String kind) {
        if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
            this.links.add(new Link(label != null && !label.isBlank() ? label : url, url, kind));
        }
        return this;
    }

    public AgentToolResult addItem(Map<String, Object> item) {
        if (item != null && !item.isEmpty()) {
            this.items.add(new LinkedHashMap<>(item));
        }
        return this;
    }

    public AgentToolResult putData(String key, Object value) {
        if (key != null && !key.isBlank() && value != null) {
            this.data.put(key, value);
        }
        return this;
    }

    public String toJson(ObjectMapper mapper) {
        try {
            return mapper.writeValueAsString(this);
        } catch (JsonProcessingException e) {
            return "{\"type\":\"" + safe(type) + "\",\"status\":\"error\",\"message\":\"tool result serialization failed\"}";
        }
    }

    public String toDisplayText() {
        StringBuilder sb = new StringBuilder();
        if (message != null && !message.isBlank()) {
            sb.append(message.trim());
        }
        if (text != null && !text.isBlank()) {
            if (!sb.isEmpty()) sb.append("\n\n");
            sb.append(text.trim());
        }
        if (!items.isEmpty()) {
            if (!sb.isEmpty()) sb.append("\n\n");
            int i = 1;
            for (Map<String, Object> item : items) {
                Object title = item.getOrDefault("title", item.get("name"));
                Object detail = item.getOrDefault("difficulty", item.get("summary"));
                sb.append(i++).append(". ").append(title != null ? title : item);
                if (detail != null && !String.valueOf(detail).isBlank()) {
                    sb.append(" - ").append(detail);
                }
                sb.append('\n');
            }
        }
        return sb.toString().trim();
    }

    private static String safe(String value) {
        return value == null ? "" : value.replace("\"", "\\\"");
    }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public List<Link> getLinks() { return links; }
    public void setLinks(List<Link> links) { this.links = links != null ? links : new ArrayList<>(); }
    public List<Map<String, Object>> getItems() { return items; }
    public void setItems(List<Map<String, Object>> items) { this.items = items != null ? items : new ArrayList<>(); }
    public Map<String, Object> getData() { return data; }
    public void setData(Map<String, Object> data) { this.data = data != null ? data : new LinkedHashMap<>(); }

    public record Link(String label, String url, String kind) {}
}
