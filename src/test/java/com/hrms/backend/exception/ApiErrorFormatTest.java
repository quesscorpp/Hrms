package com.hrms.backend.exception;

import com.hrms.backend.config.ApiResponseWrapperAdvice;
import com.hrms.backend.config.GlobalExceptionHandler;
import com.hrms.backend.dto.common.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** T-FE1 / T-FE2 (Tintu): plain unit tests, no Spring context, no database. */
class ApiErrorFormatTest {

    private final GlobalExceptionHandler global = new GlobalExceptionHandler();
    private final PayrollExceptionHandler payroll = new PayrollExceptionHandler();

    @SuppressWarnings("unchecked")
    private ApiResponse<Object> body(ResponseEntity<?> r) {
        return (ApiResponse<Object>) r.getBody();
    }

    @Test
    void payrollValidationIs400WithCodeAndEmployeeId() {
        ResponseEntity<?> r = payroll.handlePayrollValidation(
                new PayrollValidationException(42L, "MISSING_SALARY_STRUCTURE", "No salary structure"));
        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        ApiResponse<Object> b = body(r);
        assertFalse(b.isSuccess());
        assertEquals("No salary structure", b.getMessage());
        assertEquals("MISSING_SALARY_STRUCTURE", b.getErrorCode());
        assertEquals(List.of("42"), b.getDetails().get("employeeId"));
        assertNotNull(b.getTimestamp());
        assertSame(b.getDetails(), b.getErrors());
    }

    @Test
    void resourceNotFoundIs404() {
        ResponseEntity<?> r = payroll.handleResourceNotFound(new ResourceNotFoundException("Employee", 7));
        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("Employee not found: 7", body(r).getMessage());
        assertEquals("RESOURCE_NOT_FOUND", body(r).getErrorCode());
    }

    @Test
    void fieldValidationKeepsFieldErrors() {
        ResponseEntity<?> r = global.handleFieldValidation(new FieldValidationException(
                "Validation failed", Map.of("panNumber", List.of("Invalid PAN"))));
        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertEquals(List.of("Invalid PAN"), body(r).getDetails().get("panNumber"));
    }

    @Test
    void unexpectedErrorDoesNotLeakItsMessage() {
        ResponseEntity<?> r = global.handleAll(new RuntimeException("select * from secret_table failed"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, r.getStatusCode());
        assertFalse(body(r).getMessage().contains("secret_table"));
    }

    @Test
    void advice_convertsOldErrorMapToEnvelope() {
        ApiResponseWrapperAdvice advice = new ApiResponseWrapperAdvice(false);
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        servletResponse.setStatus(404);
        Object out = advice.beforeBodyWrite(
                Map.of("message", "Employee not found", "errors", Map.of()), null,
                MediaType.APPLICATION_JSON, null,
                new ServletServerHttpRequest(new MockHttpServletRequest("GET", "/api/v1/employees/9")),
                new ServletServerHttpResponse(servletResponse));
        assertInstanceOf(ApiResponse.class, out);
        assertEquals("Employee not found", ((ApiResponse<?>) out).getMessage());
        assertFalse(((ApiResponse<?>) out).isSuccess());
    }

    @Test
    void advice_successWrappedOnlyWhenSwitchedOn() {
        MockHttpServletResponse ok = new MockHttpServletResponse();
        Object plain = new ApiResponseWrapperAdvice(false).beforeBodyWrite(
                Map.of("x", 1), null, MediaType.APPLICATION_JSON, null,
                new ServletServerHttpRequest(new MockHttpServletRequest("GET", "/api/v1/a")),
                new ServletServerHttpResponse(ok));
        assertTrue(plain instanceof Map);

        Object wrapped = new ApiResponseWrapperAdvice(true).beforeBodyWrite(
                Map.of("x", 1), null, MediaType.APPLICATION_JSON, null,
                new ServletServerHttpRequest(new MockHttpServletRequest("GET", "/api/v1/a")),
                new ServletServerHttpResponse(new MockHttpServletResponse()));
        assertInstanceOf(ApiResponse.class, wrapped);
        assertTrue(((ApiResponse<?>) wrapped).isSuccess());
    }

    @Test
    void advice_neverTouchesPdfBytesOrHealth() {
        ApiResponseWrapperAdvice advice = new ApiResponseWrapperAdvice(true);
        byte[] pdf = {1, 2, 3};
        assertSame(pdf, advice.beforeBodyWrite(pdf, null, MediaType.APPLICATION_JSON, null,
                new ServletServerHttpRequest(new MockHttpServletRequest("GET", "/api/v1/payslips/1/pdf")),
                new ServletServerHttpResponse(new MockHttpServletResponse())));
        Map<String, String> health = Map.of("status", "UP");
        assertSame(health, advice.beforeBodyWrite(health, null, MediaType.APPLICATION_JSON, null,
                new ServletServerHttpRequest(new MockHttpServletRequest("GET", "/health")),
                new ServletServerHttpResponse(new MockHttpServletResponse())));
    }
}
