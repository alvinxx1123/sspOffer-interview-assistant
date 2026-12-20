package com.interview.assistant.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpJsonRpcResponse {

    private String jsonrpc = "2.0";
    private JsonNode id;
    private Object result;
    private ErrorBody error;

    public static McpJsonRpcResponse result(JsonNode id, Object result) {
        McpJsonRpcResponse response = new McpJsonRpcResponse();
        response.setId(id);
        response.setResult(result);
        return response;
    }

    public static McpJsonRpcResponse error(JsonNode id, int code, String message) {
        return error(id, code, message, null);
    }

    public static McpJsonRpcResponse error(JsonNode id, int code, String message, Object data) {
        McpJsonRpcResponse response = new McpJsonRpcResponse();
        response.setId(id);
        response.setError(new ErrorBody(code, message != null ? message : "MCP request failed", data));
        return response;
    }

    public String getJsonrpc() {
        return jsonrpc;
    }

    public void setJsonrpc(String jsonrpc) {
        this.jsonrpc = jsonrpc;
    }

    public JsonNode getId() {
        return id;
    }

    public void setId(JsonNode id) {
        this.id = id;
    }

    public Object getResult() {
        return result;
    }

    public void setResult(Object result) {
        this.result = result;
    }

    public ErrorBody getError() {
        return error;
    }

    public void setError(ErrorBody error) {
        this.error = error;
    }

    public record ErrorBody(int code, String message, Object data) {}
}
