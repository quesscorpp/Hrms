package com.hrms.backend.integration;

import com.hrms.backend.controller.DepartmentController;
import com.hrms.backend.entity.*;
import com.hrms.backend.repository.*;
import com.hrms.backend.security.JwtRequestFilter;
import com.hrms.backend.security.JwtUtil;
import com.hrms.backend.security.PayrollLockFilter;
import com.hrms.backend.service.ForgotPasswordOtpService;
import com.hrms.backend.service.OffboardingService;
import com.hrms.backend.service.TokenBlacklistService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:qa-bug-fixes-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.flyway.enabled=false",
        "app.queue.worker.enabled=false",
        "app.otp.email-mode=local",
        "app.otp.resend-cooldown-seconds=60"
})
class QaBugFixesAndConcurrencyTest {

    @Autowired private JwtUtil jwtUtil;
    @Autowired private JwtRequestFilter jwtRequestFilter;
    @Autowired private TokenBlacklistService tokenBlacklistService;
    @Autowired private PayrollLockFilter payrollLockFilter;
    @Autowired private PayrollBatchRepository payrollBatchRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private BranchRepository branchRepository;
    @Autowired private DepartmentController departmentController;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private EmployeeRepository employeeRepository;
    @Autowired private OffboardingService offboardingService;
    @Autowired private OffboardingRequestRepository offboardingRepository;
    @Autowired private ForgotPasswordOtpService otpService;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void tcM02071_logoutBlacklistsTokenImmediatelyWithout60sCacheLeak() throws Exception {
        Role empRole = roleRepository.findByName("EMPLOYEE").orElseGet(() -> {
            Role r = new Role();
            r.setName("EMPLOYEE");
            return roleRepository.save(r);
        });
        User user = userRepository.findByEmailIgnoreCase("logout.race@hrms.test").orElseGet(() -> {
            User u = new User();
            u.setEmail("logout.race@hrms.test");
            u.setPassword(passwordEncoder.encode("Pass@123"));
            u.setFullName("Logout Race User");
            u.setRole(empRole);
            u.setActive(true);
            return userRepository.save(u);
        });

        String token = jwtUtil.generateToken(user.getEmail());

        // 1st request before logout (must succeed — previously cached blacklist=false for 60s)
        MockHttpServletRequest req1 = new MockHttpServletRequest("GET", "/api/v1/employees/me");
        req1.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        jwtRequestFilter.doFilter(req1, res1, new MockFilterChain());
        assertEquals(200, res1.getStatus());

        // Logout blacklists token
        tokenBlacklistService.blacklistToken(token);

        // 2nd request immediately after logout must be rejected with 401
        MockHttpServletRequest req2 = new MockHttpServletRequest("GET", "/api/v1/employees/me");
        req2.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        jwtRequestFilter.doFilter(req2, res2, new MockFilterChain());
        assertEquals(401, res2.getStatus(), "Logged-out JWT must be rejected immediately");
    }

    @Test
    void tcM05074_concurrentDepartmentCreationAllowsOnlyOne() throws Exception {
        Organization org = new Organization();
        org.setName("Conc Dept Org");
        org.setWeeklyOffDays("SATURDAY,SUNDAY");
        org = organizationRepository.save(org);

        Branch branch = new Branch();
        branch.setName("Conc Dept HQ");
        branch.setLocation("Hyd");
        branch.setOrganization(org);
        final Branch savedBranch = branchRepository.save(branch);

        var auth = new UsernamePasswordAuthenticationToken(
                "admin@hrms.test", null, List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Integer> task = () -> {
            Department d = new Department();
            d.setName("QA Concurrent Dept");
            d.setBranch(savedBranch);
            ready.countDown();
            go.await(5, TimeUnit.SECONDS);
            ResponseEntity<?> resp = departmentController.createDepartment(d, auth);
            return resp.getStatusCode().value();
        };

        Future<Integer> f1 = pool.submit(task);
        Future<Integer> f2 = pool.submit(task);
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        go.countDown();

        List<Integer> statuses = List.of(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertEquals(1, statuses.stream().filter(s -> s == 201).count(), "Exactly one create must return 201: " + statuses);
        assertEquals(1, statuses.stream().filter(s -> s == 409).count(), "Second concurrent create must return 409: " + statuses);
        assertEquals(1, departmentRepository.findAll().stream()
                .filter(d -> "QA Concurrent Dept".equalsIgnoreCase(d.getName())).count());
    }

    @Test
    void tcM05076_concurrentOffboardingInitiationAllowsOnlyOne() throws Exception {
        Organization org = new Organization();
        org.setName("Conc Offboard Org");
        org.setWeeklyOffDays("SATURDAY,SUNDAY");
        org = organizationRepository.save(org);

        Employee emp = new Employee();
        emp.setEmployeeCode("EMP-CONC-OFF-1");
        emp.setFirstName("Race");
        emp.setLastName("Employee");
        emp.setEmail("race.offboard@hrms.test");
        emp.setStatus("ACTIVE");
        emp.setOrganization(org);
        final Long empId = employeeRepository.save(emp).getId();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<String> task = () -> {
            OffboardingRequest req = new OffboardingRequest();
            req.setEmployeeId(empId);
            req.setResignationDate(LocalDate.now());
            req.setLastWorkingDay(LocalDate.now().plusDays(30));
            req.setReason("Concurrent test");
            ready.countDown();
            go.await(5, TimeUnit.SECONDS);
            try {
                offboardingService.initiate(req, "hr@hrms.test");
                return "CREATED";
            } catch (ResponseStatusException ex) {
                return "STATUS_" + ex.getStatusCode().value();
            }
        };

        Future<String> f1 = pool.submit(task);
        Future<String> f2 = pool.submit(task);
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        go.countDown();

        List<String> outcomes = List.of(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertEquals(1, outcomes.stream().filter("CREATED"::equals).count(), "Exactly one offboarding should be created: " + outcomes);
        assertEquals(1, outcomes.stream().filter("STATUS_409"::equals).count(), "Second concurrent initiation must fail with 409: " + outcomes);
        assertEquals(1, offboardingRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(o -> empId.equals(o.getEmployeeId())).count());
    }

    @Test
    void tcM05083_concurrentSendOtpAllowsOnlyOneAndRateLimitsSecond() throws Exception {
        Role empRole = roleRepository.findByName("EMPLOYEE").orElseGet(() -> {
            Role r = new Role();
            r.setName("EMPLOYEE");
            return roleRepository.save(r);
        });
        userRepository.findByEmailIgnoreCase("otp.race@hrms.test").orElseGet(() -> {
            User u = new User();
            u.setEmail("otp.race@hrms.test");
            u.setPassword(passwordEncoder.encode("Pass@123"));
            u.setFullName("OTP Race User");
            u.setRole(empRole);
            u.setActive(true);
            return userRepository.save(u);
        });

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        AtomicReference<String> retryAfterRef = new AtomicReference<>();

        Callable<String> task = () -> {
            ready.countDown();
            go.await(5, TimeUnit.SECONDS);
            try {
                otpService.sendOtp("otp.race@hrms.test", null);
                return "SENT";
            } catch (ResponseStatusException ex) {
                if (ex.getStatusCode().value() == 429) {
                    retryAfterRef.set(ex.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
                }
                return "STATUS_" + ex.getStatusCode().value();
            }
        };

        Future<String> f1 = pool.submit(task);
        Future<String> f2 = pool.submit(task);
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        go.countDown();

        List<String> outcomes = List.of(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertEquals(1, outcomes.stream().filter("SENT"::equals).count(), "Only one OTP should be sent: " + outcomes);
        assertEquals(1, outcomes.stream().filter("STATUS_429"::equals).count(), "Second simultaneous click must get 429: " + outcomes);
        assertNotNull(retryAfterRef.get(), "429 response must include Retry-After header");
        long retrySeconds = Long.parseLong(retryAfterRef.get());
        assertTrue(retrySeconds >= 1 && retrySeconds <= 60, "Expected Retry-After in 1..60s, got " + retrySeconds);
    }

    @Test
    void bugM01001_andArrearsCalculator_allowedWhenPayrollMonthLocked() throws Exception {
        PayrollBatch locked = new PayrollBatch();
        locked.setPayrollMonth("2026-12");
        locked.setStatus(PayrollBatch.BatchStatus.LOCKED);
        locked.setVersion(1);
        payrollBatchRepository.save(locked);

        // 1. Geofence save (/api/v1/attendance/geofence) allowed even when 2026-12 is LOCKED
        MockHttpServletRequest geoReq = new MockHttpServletRequest("PUT", "/api/v1/attendance/geofence");
        geoReq.setContentType("application/json");
        geoReq.setContent("{\"radiusMeters\":200}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse geoRes = new MockHttpServletResponse();
        payrollLockFilter.doFilter(geoReq, geoRes, new MockFilterChain());
        assertEquals(200, geoRes.getStatus());

        // 2. Read-only arrears calculator allowed even when 2026-12 is LOCKED
        MockHttpServletRequest arrReq = new MockHttpServletRequest("POST", "/api/v1/payroll/calculate-arrears");
        arrReq.setContentType("application/json");
        arrReq.setContent("{\"payrollMonth\":\"2026-12\",\"revisionEffectiveDate\":\"2026-12-15\",\"oldMonthlyGross\":40000,\"newMonthlyGross\":50000}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse arrRes = new MockHttpServletResponse();
        payrollLockFilter.doFilter(arrReq, arrRes, new MockFilterChain());
        assertEquals(200, arrRes.getStatus());

        // 3. Missed-punch regularization for previous unlocked month passes PayrollLockFilter when 2026-12 is LOCKED
        MockHttpServletRequest regReq = new MockHttpServletRequest("POST", "/api/v1/attendance/regularizations");
        regReq.setContentType("application/json");
        regReq.setContent("{\"employeeId\":1,\"attendanceDate\":\"2026-11-15\",\"missedType\":\"CHECK_IN\",\"requestedCheckIn\":\"09:15\",\"reason\":\"Previous month missed punch\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse regRes = new MockHttpServletResponse();
        payrollLockFilter.doFilter(regReq, regRes, new MockFilterChain());
        assertEquals(200, regRes.getStatus());
    }
}