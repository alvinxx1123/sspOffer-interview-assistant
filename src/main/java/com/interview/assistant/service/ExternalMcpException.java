package com.interview.assistant.service;

public class ExternalMcpException extends RuntimeException {

    private final int status;

    public ExternalMcpException(int status, String message) {
        super(message);
        this.status = status;
    }

    public ExternalMcpException(int status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
