package com.hrms.backend.exception;

import com.hrms.backend.dto.common.ApiResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * Naresh's handler, kept in place.
 *
 * T-FE1 (Tintu): this is the @ControllerAdvice for PayrollValidationException and the new
 * ResourceNotFoundException. All answers now use the ApiResponse error envelope.
 *   PayrollValidationException -> 400, errorCode from the exception, details.employeeId = [id]
 *   ResourceNotFoundException  -> 404, errorCode RESOURCE_NOT_FOUND
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PayrollExceptionHandler {

    @ExceptionHandler(PayrollValidationException.class)
    public ResponseEntity<?> handlePayrollValidation(PayrollValidationException ex) {
        // T-FE1: before: { employeeId, errorCode, message }. employeeId now sits in details.
        Map<String, List<String>> details = ex.getEmployeeId() == null
                ? Map.of()
                : Map.of("employeeId", List.of(String.valueOf(ex.getEmployeeId())));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(ex.getMessage(), ex.getErrorCode(), details));
    }

    // T-FE1 (Tintu): new
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<?> handleResourceNotFound(ResourceNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage(), "RESOURCE_NOT_FOUND", Map.of()));
    }

    @ExceptionHandler(EmployeeNotLinkedException.class)
    public ResponseEntity<?> handleEmployeeNotLinked(EmployeeNotLinkedException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage(), ex.getErrorCode(), Map.of()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> handleResponseStatus(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        // T-FE1: errorCode is the HTTP reason name, e.g. NOT_FOUND, CONFLICT
        String code = HttpStatus.resolve(ex.getStatusCode().value()) != null
                ? HttpStatus.resolve(ex.getStatusCode().value()).name() : "ERROR";
        return ResponseEntity.status(ex.getStatusCode()).body(ApiResponse.error(message, code, Map.of()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(ex.getMessage(), "BAD_REQUEST", Map.of()));
    }
}
