package com.hrms.backend.dto.common;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * T-FE2 (Tintu): the one JSON envelope every REST endpoint answers with.
 *
 * Success: { "success": true,  "data": {...}, "timestamp": "..." }
 * Error:   { "success": false, "message": "...", "errorCode": "...",
 *            "details": { "field": ["problem"] }, "timestamp": "..." }
 *
 * The frontend toast shows {@code message}; forms read {@code details}.
 * {@code errors} is a read-only copy of {@code details}: the old frontend code
 * and old tests read {@code errors}, so it stays until they are changed.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiResponse<T> {

    private final boolean success;
    private final T data;
    private final String message;
    private final String errorCode;
    private final Map<String, List<String>> details;
    private final String timestamp;

    private ApiResponse(boolean success, T data, String message, String errorCode,
                        Map<String, List<String>> details) {
        this.success = success;
        this.data = data;
        this.message = message;
        this.errorCode = errorCode;
        this.details = details;
        this.timestamp = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, null, null);
    }

    public static <T> ApiResponse<T> ok(T data, String message) {
        return new ApiResponse<>(true, data, message, null, null);
    }

    public static <T> ApiResponse<T> error(String message) {
        return new ApiResponse<>(false, null, message, null, Map.of());
    }

    public static <T> ApiResponse<T> error(String message, String errorCode,
                                           Map<String, List<String>> details) {
        return new ApiResponse<>(false, null, message, errorCode,
                details != null ? details : Map.of());
    }

    public boolean isSuccess() { return success; }
    public T getData() { return data; }
    public String getMessage() { return message; }
    public String getErrorCode() { return errorCode; }
    public Map<String, List<String>> getDetails() { return details; }
    public String getTimestamp() { return timestamp; }

    /** Backward-compatible alias of {@code details} (only present on errors). */
    @JsonProperty("errors")
    public Map<String, List<String>> getErrors() { return details; }

    @JsonIgnore
    public boolean isError() { return !success; }
}
