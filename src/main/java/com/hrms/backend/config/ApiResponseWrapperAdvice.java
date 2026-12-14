package com.hrms.backend.config;

import com.hrms.backend.dto.common.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.MethodParameter;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.List;
import java.util.Map;

/**
 * T-FE2 (Tintu): puts every JSON response of the controllers into {@link ApiResponse}
 * so that no controller has to be edited.
 *
 *  - Error bodies (HTTP 400 and above) that are not an ApiResponse yet, for example the old
 *    Map.of("message", ..., "errors", ...), are always converted. "message" and "errors" stay
 *    in the body, so old readers and old tests keep working.
 *  - Success bodies are wrapped ONLY when  hrms.api.wrap-success=true  (default false).
 *    Reason: many existing tests read plain JSON such as $.totalEmployeesProcessed. Switch it
 *    on in application.properties once those tests are changed to read $.data.xxx.
 *  - Never touched: files and PDFs (byte[], Resource), plain String bodies, non-JSON content,
 *    health and Swagger/OpenAPI paths.
 */
@RestControllerAdvice
public class ApiResponseWrapperAdvice implements ResponseBodyAdvice<Object> {

    private final boolean wrapSuccess;

    public ApiResponseWrapperAdvice(@Value("${hrms.api.wrap-success:false}") boolean wrapSuccess) {
        this.wrapSuccess = wrapSuccess;
    }

    @Override
    public boolean supports(MethodParameter returnType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Object beforeBodyWrite(Object body, MethodParameter returnType,
                                  MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        if (body == null || body instanceof ApiResponse
                || body instanceof byte[] || body instanceof Resource || body instanceof CharSequence) {
            return body;
        }
        if (selectedContentType == null
                || !(MediaType.APPLICATION_JSON.isCompatibleWith(selectedContentType)
                     || "json".equalsIgnoreCase(selectedContentType.getSubtype())
                     || selectedContentType.getSubtype().endsWith("+json"))) {
            return body;
        }
        if (isExcludedPath(request.getURI().getPath())) {
            return body;
        }

        int status = 200;
        if (response instanceof ServletServerHttpResponse servletResponse) {
            status = servletResponse.getServletResponse().getStatus();
        }

        if (status >= 400) {
            return toErrorEnvelope(body);
        }
        if (status == 204 || !wrapSuccess) {
            return body;
        }
        return ApiResponse.ok(body);
    }

    @SuppressWarnings("unchecked")
    private ApiResponse<Object> toErrorEnvelope(Object body) {
        if (body instanceof Map<?, ?> map) {
            Object message = map.get("message");
            if (message == null) message = map.get("error");
            Object code = map.get("errorCode");
            Map<String, List<String>> details = Map.of();
            Object errors = map.get("errors");
            if (errors instanceof Map<?, ?> m && !m.isEmpty()) {
                details = (Map<String, List<String>>) m;
            }
            return ApiResponse.error(message != null ? String.valueOf(message) : "Request failed",
                    code != null ? String.valueOf(code) : null, details);
        }
        return ApiResponse.error("Request failed");
    }

    private boolean isExcludedPath(String path) {
        return path == null
                || path.equals("/health") || path.equals("/api/v1/health")
                || path.startsWith("/swagger-ui") || path.startsWith("/v3/api-docs")
                || path.startsWith("/actuator");
    }
}
