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

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PayrollExceptionHandler {

    @ExceptionHandler(StrictWorkTimeException.class)
    public ResponseEntity<?> handleStrictWorkTime(StrictWorkTimeException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(ApiResponse.error(ex.getMessage(), ex.getErrorCode(), Map.of()));
    }

    @ExceptionHandler(PayrollValidationException.class)
    public ResponseEntity<?> handlePayrollValidation(PayrollValidationException ex) {
        Map<String, List<String>> details = ex.getEmployeeId() == null
                ? Map.of()
                : Map.of("employeeId", List.of(String.valueOf(ex.getEmployeeId())));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(ex.getMessage(), ex.getErrorCode(), details));
    }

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