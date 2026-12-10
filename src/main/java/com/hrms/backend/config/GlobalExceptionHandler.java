package com.hrms.backend.config;

import com.hrms.backend.dto.common.ApiResponse;
import com.hrms.backend.exception.FieldValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Naresh's handler, kept in place (same package, same handlers).
 *
 * T-FE1 (Tintu) changes, each marked below:
 *  1. build() now returns the standard ApiResponse error envelope
 *     (success=false, message, errorCode, details, timestamp, plus "errors" alias).
 *  2. New handlers: unreadable JSON body, wrong parameter type, unknown URL, wrong HTTP method.
 *     Before, an unknown URL fell into handleAll and came back as 500.
 *  3. handleAll no longer sends ex.getMessage() to the browser (it can contain SQL or class names);
 *     the real error is logged with the requestId from RequestIdFilter instead.
 *
 * PayrollValidationException and ResourceNotFoundException are handled in
 * com.hrms.backend.exception.PayrollExceptionHandler (it runs first).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    // T-FE1: logger for the 500 handler
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(FieldValidationException.class)
    public ResponseEntity<?> handleFieldValidation(FieldValidationException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), "VALIDATION_FAILED", ex.getErrors());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        Map<String, List<String>> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(fe ->
                errors.computeIfAbsent(fe.getField(), k -> new ArrayList<>()).add(fe.getDefaultMessage()));
        return build(HttpStatus.BAD_REQUEST, "Validation failed", "VALIDATION_FAILED", errors);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> handleIllegalArgument(IllegalArgumentException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), "BAD_REQUEST", Map.of());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<?> handleDataIntegrity(DataIntegrityViolationException ex) {
        String root = ex.getMostSpecificCause() != null ? ex.getMostSpecificCause().getMessage() : "";
        if (root != null && root.toLowerCase().contains("employee_code")) {
            return build(HttpStatus.BAD_REQUEST, "Employee code already exists", "DUPLICATE_EMPLOYEE_CODE",
                    Map.of("employeeCode", List.of("Employee code already exists")));
        }
        return build(HttpStatus.BAD_REQUEST, "Database constraint violation", "DATA_INTEGRITY", Map.of());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<?> handleAccessDenied(AccessDeniedException ex) {
        return build(HttpStatus.FORBIDDEN, "You do not have permission to perform this action", "FORBIDDEN", Map.of());
    }

    // ---- T-FE1 (Tintu): new handlers --------------------------------------------------------

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return build(HttpStatus.BAD_REQUEST, "Request body is missing or is not valid JSON", "MALFORMED_REQUEST", Map.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<?> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String name = ex.getName();
        return build(HttpStatus.BAD_REQUEST, "Invalid value for '" + name + "'", "INVALID_PARAMETER",
                Map.of(name, List.of("Invalid value")));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<?> handleNoResource(NoResourceFoundException ex) {
        return build(HttpStatus.NOT_FOUND, "The requested resource was not found", "NOT_FOUND", Map.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<?> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return build(HttpStatus.METHOD_NOT_ALLOWED, "HTTP method " + ex.getMethod() + " is not supported here",
                "METHOD_NOT_ALLOWED", Map.of());
    }

    // ---- last resort ---------------------------------------------------------------------------

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handleAll(Exception ex) {
        // T-FE1: was build(500, ex.getMessage(), ...) - the raw message must not reach the browser.
        log.error("Unhandled exception", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong on the server. Please try again or contact support.",
                "INTERNAL_ERROR", Map.of());
    }

    // T-FE1: was a Map with message + errors; now the ApiResponse envelope (still has message + errors).
    private ResponseEntity<?> build(HttpStatus status, String message, String errorCode,
                                    Map<String, List<String>> errors) {
        return ResponseEntity.status(status).body(ApiResponse.error(message, errorCode, errors));
    }
}
