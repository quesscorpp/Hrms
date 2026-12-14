package com.hrms.backend.exception;

import org.springframework.http.HttpStatus;

public class StrictWorkTimeException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    public StrictWorkTimeException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}