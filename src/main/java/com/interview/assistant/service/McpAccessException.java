package com.interview.assistant.service;

public class McpAccessException extends RuntimeException {

    private final int httpStatus;
    private final int jsonRpcCode;
    private final Object data;

    public McpAccessException(int httpStatus, int jsonRpcCode, String message) {
        this(httpStatus, jsonRpcCode, message, null);
    }

    public McpAccessException(int httpStatus, int jsonRpcCode, String message, Object data) {
        super(message);
        this.httpStatus = httpStatus;
        this.jsonRpcCode = jsonRpcCode;
        this.data = data;
    }

    public Object getData() {
        return data;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public int getJsonRpcCode() {
        return jsonRpcCode;
    }
}
