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
import org.springframework.web.HttpMediaTypeNotSupportedException;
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

@RestControllerAdvice
public class GlobalExceptionHandler {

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
        if (root != null && root.toLowerCase().contains("email")) {
            return build(HttpStatus.CONFLICT, "A user with this email already exists", "DUPLICATE_EMAIL",
                    Map.of("email", List.of("A user with this email already exists")));
        }
        return build(HttpStatus.BAD_REQUEST, "Database constraint violation", "DATA_INTEGRITY", Map.of());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<?> handleAccessDenied(AccessDeniedException ex) {
        return build(HttpStatus.FORBIDDEN, "You do not have permission to perform this action", "FORBIDDEN", Map.of());
    }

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

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<?> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        String contentType = ex.getContentType() != null ? ex.getContentType().toString() : "unknown";
        return build(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Content-Type '" + contentType + "' is not supported. Use 'application/json'.",
                "UNSUPPORTED_MEDIA_TYPE", Map.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handleAll(Exception ex) {
        log.error("Unhandled exception", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong on the server. Please try again or contact support.",
                "INTERNAL_ERROR", Map.of());
    }

    private ResponseEntity<?> build(HttpStatus status, String message, String errorCode,
                                    Map<String, List<String>> errors) {
        return ResponseEntity.status(status).body(ApiResponse.error(message, errorCode, errors));
    }
}