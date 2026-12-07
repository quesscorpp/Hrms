package com.hrms.backend.exception;

import java.util.List;
import java.util.Map;

public class FieldValidationException extends RuntimeException {
    private final Map<String, List<String>> errors;

    public FieldValidationException(String message, Map<String, List<String>> errors) {
        super(message);
        this.errors = errors;
    }

    public Map<String, List<String>> getErrors() {
        return errors;
    }
}