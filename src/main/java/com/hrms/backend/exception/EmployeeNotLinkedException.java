package com.hrms.backend.exception;

public class EmployeeNotLinkedException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String errorCode = "EMPLOYEE_NOT_LINKED";

    public EmployeeNotLinkedException(String message) {
        super(message);
    }

    public String getErrorCode() {
        return errorCode;
    }
}