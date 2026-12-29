package com.hrms.backend.security;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.PayrollBatch.BatchStatus;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.PayrollBatchRepository;
import com.hrms.backend.repository.SystemFlagRepository;
import com.hrms.backend.service.PayrollFreezeService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class PayrollLockFilter extends OncePerRequestFilter {

    public static final String ADMIN_OVERRIDE_HEADER = "X-Admin-Override";
    public static final String OVERRIDE_REASON_HEADER = "X-Override-Reason";

    private static final Pattern YEAR_MONTH_PATTERN = Pattern.compile("\\b(20\\d{2}-(?:0[1-9]|1[0-2]))\\b");

    private final PayrollBatchRepository payrollBatchRepository;
    private final SystemFlagRepository systemFlagRepository;
    private final AuditLogRepository auditLogRepository;

    public PayrollLockFilter(PayrollBatchRepository payrollBatchRepository) {
        this(payrollBatchRepository, null, null);
    }

    @Autowired
    public PayrollLockFilter(PayrollBatchRepository payrollBatchRepository,
                             SystemFlagRepository systemFlagRepository,
                             AuditLogRepository auditLogRepository) {
        this.payrollBatchRepository = payrollBatchRepository;
        this.systemFlagRepository = systemFlagRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String method = request.getMethod();
        String uri = request.getRequestURI();

        boolean isWriteMethod = "POST".equalsIgnoreCase(method)
                || "PUT".equalsIgnoreCase(method)
                || "PATCH".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method);

        if (!isWriteMethod || uri.startsWith("/api/v1/payroll/freeze") || uri.startsWith("/api/v1/payroll/jobs")) {
            filterChain.doFilter(request, response);
            return;
        }

        boolean isGeofenceConfig = uri.equals("/api/v1/attendance/geofence")
                || uri.startsWith("/api/v1/attendance/geofence/")
                || uri.equals("/api/v1/admin/geofence-config")
                || uri.startsWith("/api/v1/admin/geofence-config/");
        boolean isRegularization = uri.equals("/api/v1/attendance/regularizations")
                || uri.startsWith("/api/v1/attendance/regularizations/");

        boolean isFreezeProtected = (uri.startsWith("/api/v1/attendance") && !isGeofenceConfig)
                || uri.startsWith("/api/v1/salary")
                || uri.startsWith("/api/v1/payroll/structure")
                || uri.startsWith("/api/v1/payroll/components")
                || uri.startsWith("/api/v1/payroll/revisions");

        if (isFreezeProtected && isPayrollFreezeActive()) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            boolean overrideRequested = "true".equalsIgnoreCase(request.getHeader(ADMIN_OVERRIDE_HEADER));

            if (overrideRequested && isSuperAdmin(auth)) {
                logFreezeOverride(auth, method, uri, request.getHeader(OVERRIDE_REASON_HEADER));
            } else {
                writeForbidden(
                        request,
                        response,
                        "PAYROLL_FREEZE_ACTIVE",
                        "Payroll freeze is active. Routine attendance and salary structure modifications are blocked. Use SUPER_ADMIN X-Admin-Override for emergency hotfixes."
                );
                return;
            }
        }

        // Geofence config & read-only calculators do not mutate payroll/attendance;
        // regularization lock checks run in TimeRegularizationService using the actual attendanceDate.
        boolean isMonthlyLockProtected = (uri.startsWith("/api/v1/attendance") && !isGeofenceConfig && !isRegularization)
                || uri.startsWith("/api/v1/salary")
                || (uri.startsWith("/api/v1/payroll")
                    && !uri.startsWith("/api/v1/payroll/calculate-single")
                    && !uri.startsWith("/api/v1/payroll/calculate-arrears")
                    && !uri.startsWith("/api/v1/payroll/evaluate-formula")
                    && !uri.startsWith("/api/v1/payroll/batches")
                    && !uri.startsWith("/api/v1/payroll/draft")
                    && !uri.startsWith("/api/v1/payroll/freeze")
                    && !uri.startsWith("/api/v1/payroll/jobs"));

        if (!isMonthlyLockProtected) {
            filterChain.doFilter(request, response);
            return;
        }

        String contentType = request.getContentType();
        HttpServletRequest requestToPass = request;
        String bodyText = "";

        if (contentType == null || !contentType.toLowerCase().startsWith("multipart/")) {
            CachedBodyHttpServletRequest wrappedRequest = new CachedBodyHttpServletRequest(request);
            requestToPass = wrappedRequest;
            bodyText = wrappedRequest.getCachedBodyAsString();
        }

        String targetMonth = extractYearMonth(uri, request.getQueryString(), bodyText);
        if (targetMonth == null && uri.startsWith("/api/v1/attendance")) {
            targetMonth = YearMonth.now().toString();
        }

        if (targetMonth != null
                && payrollBatchRepository.existsByPayrollMonthAndStatus(targetMonth, BatchStatus.LOCKED)) {
            writeForbidden(
                    request,
                    response,
                    "PAYROLL_MONTH_LOCKED",
                    "Payroll batch for " + targetMonth
                            + " is LOCKED. Modifications to salary or attendance for this month are prohibited."
            );
            return;
        }

        filterChain.doFilter(requestToPass, response);
    }

    private boolean isPayrollFreezeActive() {
        if (systemFlagRepository == null) {
            return false;
        }
        return systemFlagRepository.findByFlagKeyIgnoreCase(PayrollFreezeService.PAYROLL_FREEZE_KEY)
                .map(flag -> Boolean.TRUE.equals(flag.getEnabled()))
                .orElse(false);
    }

    private boolean isSuperAdmin(Authentication auth) {
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_SUPER_ADMIN"::equals);
    }

    private void logFreezeOverride(Authentication auth, String method, String uri, String reason) {
        if (auditLogRepository == null) {
            return;
        }
        String actor = (auth != null && auth.getName() != null) ? auth.getName() : "SUPER_ADMIN";
        String safeReason = (reason == null || reason.isBlank()) ? "Emergency hotfix override" : reason.trim();
        auditLogRepository.save(new AuditLog(
                "PAYROLL_FREEZE_OVERRIDE",
                "PayrollFreeze",
                0L,
                actor,
                "Admin override allowed " + method + " " + uri + " | reason=" + safeReason
        ));
    }

    private void writeForbidden(HttpServletRequest request,
                                HttpServletResponse response,
                                String errorCode,
                                String message) throws IOException {
        String origin = request.getHeader("Origin");
        if (origin != null && response.getHeader("Access-Control-Allow-Origin") == null) {
            response.setHeader("Access-Control-Allow-Origin", origin);
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.getWriter().write(
                "{\"success\":false,\"status\":403,\"error\":\"Forbidden\",\"errorCode\":\""
                        + errorCode
                        + "\",\"message\":\""
                        + message.replace("\"", "\\\"")
                        + "\",\"errors\":{}}"
        );
    }

    private String extractYearMonth(String uri, String query, String body) {
        for (String source : new String[]{uri, query, body}) {
            if (source == null || source.isBlank()) continue;
            Matcher matcher = YEAR_MONTH_PATTERN.matcher(source);
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        return null;
    }

    private static class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {
        private final byte[] cachedBody;

        CachedBodyHttpServletRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.cachedBody = request.getInputStream().readAllBytes();
        }

        String getCachedBodyAsString() {
            return new String(cachedBody, StandardCharsets.UTF_8);
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream bais = new ByteArrayInputStream(cachedBody);
            return new ServletInputStream() {
                @Override public boolean isFinished() { return bais.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener readListener) {}
                @Override public int read() { return bais.read(); }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}