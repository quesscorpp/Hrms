package com.hrms.backend.exception;

/**
 * T-FE1 (Tintu): throw this when a record does not exist.
 * The handler turns it into HTTP 404 with the standard error format.
 *
 *   throw new ResourceNotFoundException("Employee", id);
 *   throw new ResourceNotFoundException("Payslip not found");
 */
public class ResourceNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ResourceNotFoundException(String message) {
        super(message);
    }

    public ResourceNotFoundException(String resource, Object id) {
        super(resource + " not found: " + id);
    }
}
