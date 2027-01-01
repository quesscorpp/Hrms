package com.hrms.backend.security;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.PayrollBatch.BatchStatus;
import com.hrms.backend.entity.SystemFlag;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.PayrollBatchRepository;
import com.hrms.backend.repository.SystemFlagRepository;
import com.hrms.backend.service.PayrollFreezeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollLockFilterTest {

    @Mock private PayrollBatchRepository payrollBatchRepository;
    @Mock private SystemFlagRepository systemFlagRepository;
    @Mock private AuditLogRepository auditLogRepository;

    private PayrollLockFilter filter;

    @BeforeEach
    void setUp() {
        filter = new PayrollLockFilter(payrollBatchRepository, systemFlagRepository, auditLogRepository);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void geofenceSave_bypassesMonthlyPayrollLockAndPayrollFreeze() throws Exception {
        SystemFlag activeFreeze = new SystemFlag(
                PayrollFreezeService.PAYROLL_FREEZE_KEY, true, "Month-end close", "hr@hrms.test");
        lenient().when(systemFlagRepository.findByFlagKeyIgnoreCase(PayrollFreezeService.PAYROLL_FREEZE_KEY))
                .thenReturn(Optional.of(activeFreeze));
        lenient().when(payrollBatchRepository.existsByPayrollMonthAndStatus(YearMonth.now().toString(), BatchStatus.LOCKED))
                .thenReturn(true);

        // 1. PUT /api/v1/attendance/geofence bypasses both lock and freeze
        MockHttpServletRequest putGeofence = new MockHttpServletRequest("PUT", "/api/v1/attendance/geofence");
        putGeofence.setContentType("application/json");
        putGeofence.setContent("{\"radiusMeters\":250,\"latitude\":17.4482,\"longitude\":78.3915}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse putRes = new MockHttpServletResponse();
        MockFilterChain putChain = new MockFilterChain();

        filter.doFilter(putGeofence, putRes, putChain);
        assertEquals(200, putRes.getStatus());
        assertNotNull(putChain.getRequest(), "Geofence PUT must reach downstream handler");

        // 2. POST /api/v1/admin/geofence-config bypasses both lock and freeze
        MockHttpServletRequest adminGeofence = new MockHttpServletRequest("POST", "/api/v1/admin/geofence-config");
        adminGeofence.setContentType("application/json");
        adminGeofence.setContent("{\"radiusMeters\":300}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse adminRes = new MockHttpServletResponse();
        MockFilterChain adminChain = new MockFilterChain();

        filter.doFilter(adminGeofence, adminRes, adminChain);
        assertEquals(200, adminRes.getStatus());
        assertNotNull(adminChain.getRequest(), "Admin geofence-config POST must reach downstream handler");

        verify(payrollBatchRepository, never()).existsByPayrollMonthAndStatus(any(), any());
    }

    @Test
    void regularizations_bypassFilterCurrentMonthLockSoServiceChecksAttendanceDate() throws Exception {
        when(systemFlagRepository.findByFlagKeyIgnoreCase(PayrollFreezeService.PAYROLL_FREEZE_KEY))
                .thenReturn(Optional.empty());

        MockHttpServletRequest regReq = new MockHttpServletRequest("POST", "/api/v1/attendance/regularizations");
        regReq.setContentType("application/json");
        regReq.setContent("{\"employeeId\":1,\"attendanceDate\":\"2026-11-15\",\"reason\":\"Forgot punch\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse regRes = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(regReq, regRes, chain);

        assertEquals(200, regRes.getStatus());
        assertNotNull(chain.getRequest(), "Regularization POST must delegate month-lock check to service");
        verify(payrollBatchRepository, never()).existsByPayrollMonthAndStatus(any(), any());
    }

    @Test
    void lockedCurrentMonth_blocksRoutineAttendanceWriteAndLockedPayrollWrite() throws Exception {
        String currentMonth = YearMonth.now().toString();
        when(systemFlagRepository.findByFlagKeyIgnoreCase(PayrollFreezeService.PAYROLL_FREEZE_KEY))
                .thenReturn(Optional.empty());
        when(payrollBatchRepository.existsByPayrollMonthAndStatus(currentMonth, BatchStatus.LOCKED))
                .thenReturn(true);

        // 1. Attendance check-in blocked with 403 PAYROLL_MONTH_LOCKED
        MockHttpServletRequest checkInReq = new MockHttpServletRequest("POST", "/api/v1/attendance/check-in");
        checkInReq.addHeader("Origin", "http://localhost:3000");
        checkInReq.setContentType("application/json");
        checkInReq.setContent("{\"employeeId\":1}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse checkInRes = new MockHttpServletResponse();
        MockFilterChain checkInChain = new MockFilterChain();

        filter.doFilter(checkInReq, checkInRes, checkInChain);

        assertEquals(403, checkInRes.getStatus());
        assertTrue(checkInRes.getContentAsString().contains("PAYROLL_MONTH_LOCKED"));
        assertEquals("http://localhost:3000", checkInRes.getHeader("Access-Control-Allow-Origin"));
        assertNull(checkInChain.getRequest());

        // 2. Payroll write targeting locked month in JSON body is blocked
        when(payrollBatchRepository.existsByPayrollMonthAndStatus("2026-11", BatchStatus.LOCKED))
                .thenReturn(true);
        MockHttpServletRequest payrollReq = new MockHttpServletRequest("POST", "/api/v1/payroll/process");
        payrollReq.setContentType("application/json");
        payrollReq.setContent("{\"payrollMonth\":\"2026-11\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse payrollRes = new MockHttpServletResponse();

        filter.doFilter(payrollReq, payrollRes, new MockFilterChain());

        assertEquals(403, payrollRes.getStatus());
        assertTrue(payrollRes.getContentAsString().contains("2026-11"));
    }

    @Test
    void payrollFreeze_blocksNonSuperAdminAndAllowsSuperAdminOverrideWithAudit() throws Exception {
        SystemFlag activeFreeze = new SystemFlag(
                PayrollFreezeService.PAYROLL_FREEZE_KEY, true, "Final payroll run", "fin@hrms.test");
        when(systemFlagRepository.findByFlagKeyIgnoreCase(PayrollFreezeService.PAYROLL_FREEZE_KEY))
                .thenReturn(Optional.of(activeFreeze));

        // 1. HR_ADMIN blocked even if header is set
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("hr@hrms.test", "pw",
                        List.of(new SimpleGrantedAuthority("ROLE_HR_ADMIN"))));

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("PUT", "/api/v1/salary/structures/1");
        blockedReq.addHeader(PayrollLockFilter.ADMIN_OVERRIDE_HEADER, "true");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();

        filter.doFilter(blockedReq, blockedRes, new MockFilterChain());

        assertEquals(403, blockedRes.getStatus());
        assertTrue(blockedRes.getContentAsString().contains("PAYROLL_FREEZE_ACTIVE"));
        verify(auditLogRepository, never()).save(any(AuditLog.class));

        // 2. SUPER_ADMIN with X-Admin-Override: true allowed and audited
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("super@hrms.test", "pw",
                        List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"))));

        MockHttpServletRequest overrideReq = new MockHttpServletRequest("PUT", "/api/v1/salary/structures/1");
        overrideReq.addHeader(PayrollLockFilter.ADMIN_OVERRIDE_HEADER, "true");
        overrideReq.addHeader(PayrollLockFilter.OVERRIDE_REASON_HEADER, "Emergency statutory hotfix");
        overrideReq.setContentType("application/json");
        overrideReq.setContent("{\"basic\":25000}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse overrideRes = new MockHttpServletResponse();
        MockFilterChain overrideChain = new MockFilterChain();

        filter.doFilter(overrideReq, overrideRes, overrideChain);

        assertEquals(200, overrideRes.getStatus());
        assertNotNull(overrideChain.getRequest());
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    void readMethodsAndReadOnlyCalculators_alwaysPassThrough() throws Exception {
        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/api/v1/attendance/today/1");
        MockHttpServletResponse getRes = new MockHttpServletResponse();
        MockFilterChain getChain = new MockFilterChain();

        filter.doFilter(getReq, getRes, getChain);
        assertEquals(200, getRes.getStatus());
        assertNotNull(getChain.getRequest());

        MockHttpServletRequest freezeToggleReq = new MockHttpServletRequest("PUT", "/api/v1/payroll/freeze");
        MockHttpServletResponse freezeRes = new MockHttpServletResponse();
        MockFilterChain freezeChain = new MockFilterChain();

        filter.doFilter(freezeToggleReq, freezeRes, freezeChain);
        assertEquals(200, freezeRes.getStatus());
        assertNotNull(freezeChain.getRequest());
    }
}