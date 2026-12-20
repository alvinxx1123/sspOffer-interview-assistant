package com.interview.assistant.service;

public class McpAccessException extends RuntimeException {

    private final int httpStatus;
    private final int jsonRpcCode;

    public McpAccessException(int httpStatus, int jsonRpcCode, String message) {
        super(message);
        this.httpStatus = httpStatus;
        this.jsonRpcCode = jsonRpcCode;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public int getJsonRpcCode() {
        return jsonRpcCode;
    }
}
