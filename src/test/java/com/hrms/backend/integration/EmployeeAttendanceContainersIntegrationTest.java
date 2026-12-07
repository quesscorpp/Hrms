package com.hrms.backend.integration;

import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.RoleRepository;
import com.hrms.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.flyway.enabled=true",
                "spring.jpa.hibernate.ddl-auto=update",
                "app.storage.type=local"
        }
)
class EmployeeAttendanceContainersIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("hrms_it")
            .withUsername("hrms_test")
            .withPassword("hrms_test_pass");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.data.redis.url", () -> "redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379));
    }

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private StringRedisTemplate redisTemplate;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    private static final String HR_EMAIL = "hr.container@hrms.test";
    private static final String HR_PASS = "HrTest@123";
    private static final String EMP_EMAIL = "emp.container@hrms.test";
    private static final String EMP_PASS = "EmpTest@123";

    @BeforeEach
    void seedUsers() {
        Role hrRole = ensureRole("HR_ADMIN");
        Role empRole = ensureRole("EMPLOYEE");
        ensureUser(HR_EMAIL, HR_PASS, "HR Container Admin", hrRole);
        ensureUser(EMP_EMAIL, EMP_PASS, "Container Employee", empRole);
    }

    @Test
    void endToEndEmployeeCreationAndAttendanceFlowWithRealPostgresAndRedis() throws Exception {
        // 1. Login as HR_ADMIN via real HTTP
        HttpResponse<String> hrLoginRes = post("/api/v1/auth/login", null, Map.of(
                "email", HR_EMAIL,
                "password", HR_PASS
        ));
        assertEquals(200, hrLoginRes.statusCode());
        JsonNode hrLoginJson = objectMapper.readTree(hrLoginRes.body());
        String hrToken = hrLoginJson.get("token").asString();
        assertNotNull(hrToken);
        assertEquals("HR_ADMIN", hrLoginJson.get("role").asString());

        // 2. Create Shift and Department, then assign Shift to Department
        HttpResponse<String> shiftRes = post("/api/v1/shifts", hrToken, Map.of(
                "name", "Container General Shift",
                "startTime", "09:00:00",
                "endTime", "18:00:00",
                "breakDurationMinutes", 60,
                "gracePeriodMinutes", 15,
                "weeklyOffDays", List.of("SUNDAY")
        ));
        assertEquals(201, shiftRes.statusCode());
        long shiftId = objectMapper.readTree(shiftRes.body()).get("id").asLong();

        HttpResponse<String> deptRes = post("/api/v1/departments", hrToken, Map.of(
                "name", "Platform Engineering",
                "code", "PLAT",
                "description", "Container IT Department"
        ));
        assertEquals(201, deptRes.statusCode());
        long deptId = objectMapper.readTree(deptRes.body()).get("id").asLong();

        HttpResponse<String> assignDeptShiftRes = post(
                "/api/v1/departments/" + deptId + "/assign-shift",
                hrToken,
                Map.of("shiftId", shiftId)
        );
        assertEquals(200, assignDeptShiftRes.statusCode());

        // 3. Create Employee without employeeCode -> PostgreSQL sequence generates EMP001+
        Map<String, Object> empPayload = new LinkedHashMap<>();
        empPayload.put("firstName", "Kiran");
        empPayload.put("lastName", "Varma");
        empPayload.put("email", EMP_EMAIL);
        empPayload.put("phone", "9876543210");
        empPayload.put("dateOfBirth", "1998-04-12");
        empPayload.put("gender", "MALE");
        empPayload.put("department", "Platform Engineering");
        empPayload.put("designation", "Java Developer");
        empPayload.put("joiningDate", LocalDate.now().toString());
        empPayload.put("employmentType", "FULL_TIME");
        empPayload.put("panNumber", "ABCDE1234F");
        empPayload.put("bankName", "SBI");
        empPayload.put("accountHolderName", "Kiran Varma");
        empPayload.put("accountNumber", "123456789012");
        empPayload.put("ifscCode", "SBIN0001234");

        HttpResponse<String> createEmpRes = post("/api/v1/employees", hrToken, empPayload);
        assertEquals(201, createEmpRes.statusCode(), createEmpRes.body());
        JsonNode empJson = objectMapper.readTree(createEmpRes.body());
        long employeeId = empJson.get("id").asLong();
        String generatedCode = empJson.get("employeeCode").asString();
        assertTrue(generatedCode.startsWith("EMP"), "Expected auto-generated EMP code, got: " + generatedCode);

        // Assign shift to the newly created employee
        HttpResponse<String> assignEmpShiftRes = post(
                "/api/v1/employees/" + employeeId + "/assign-shift",
                hrToken,
                Map.of("shiftId", shiftId)
        );
        assertEquals(200, assignEmpShiftRes.statusCode());

        // 4. Duplicate employeeCode must return 400 with standardized { message, errors }
        Map<String, Object> dupPayload = new LinkedHashMap<>(empPayload);
        dupPayload.put("email", "duplicate.container@hrms.test");
        dupPayload.put("employeeCode", generatedCode);
        HttpResponse<String> dupRes = post("/api/v1/employees", hrToken, dupPayload);
        assertEquals(400, dupRes.statusCode());
        JsonNode dupJson = objectMapper.readTree(dupRes.body());
        assertTrue(dupJson.path("errors").has("employeeCode"));

        // 5. Login as EMPLOYEE -> verify employeeId in response & RBAC enforcement
        HttpResponse<String> empLoginRes = post("/api/v1/auth/login", null, Map.of(
                "email", EMP_EMAIL,
                "password", EMP_PASS
        ));
        assertEquals(200, empLoginRes.statusCode());
        JsonNode empLoginJson = objectMapper.readTree(empLoginRes.body());
        String empToken = empLoginJson.get("token").asString();
        assertEquals(employeeId, empLoginJson.get("employeeId").asLong());

        // EMPLOYEE cannot create employees or trigger daily aggregation
        assertEquals(403, post("/api/v1/employees", empToken, empPayload).statusCode());
        assertEquals(403, post("/api/v1/attendance/aggregate/" + LocalDate.now(), empToken, Map.of()).statusCode());

        // EMPLOYEE can self-edit allowed fields only (department/designation ignored)
        HttpResponse<String> selfEditRes = put("/api/v1/employees/me", empToken, Map.of(
                "phone", "9123456789",
                "emergencyContactName", "Suresh Varma",
                "department", "HackedDept"
        ));
        assertEquals(200, selfEditRes.statusCode());
        JsonNode updatedSelf = objectMapper.readTree(selfEditRes.body());
        assertEquals("9123456789", updatedSelf.get("phone").asString());
        assertEquals("Platform Engineering", updatedSelf.get("department").asString());

        // 6. Attendance Check-In -> verifies PostgreSQL persistence AND real Redis cache key
        HttpResponse<String> checkInRes = post("/api/v1/attendance/check-in", empToken, Map.of("employeeId", employeeId));
        assertEquals(201, checkInRes.statusCode(), checkInRes.body());

        String expectedRedisKey = "attendance:checkin:EMP" + String.format("%03d", employeeId);
        String cachedCheckIn = redisTemplate.opsForValue().get(expectedRedisKey);
        assertNotNull(cachedCheckIn, "Expected check-in timestamp cached in real Redis under " + expectedRedisKey);

        // Duplicate check-in returns 400
        assertEquals(400, post("/api/v1/attendance/check-in", empToken, Map.of("employeeId", employeeId)).statusCode());

        // Today status reflects checkedIn=true, checkedOut=false
        HttpResponse<String> todayRes = get("/api/v1/attendance/today/" + employeeId, empToken);
        assertEquals(200, todayRes.statusCode());
        JsonNode todayJson = objectMapper.readTree(todayRes.body());
        assertTrue(todayJson.get("checkedIn").asBoolean());
        assertFalse(todayJson.get("checkedOut").asBoolean());

        // Check-Out -> returns 200 and workingMinutes
        HttpResponse<String> checkOutRes = post("/api/v1/attendance/check-out", empToken, Map.of("employeeId", employeeId));
        assertEquals(200, checkOutRes.statusCode(), checkOutRes.body());
        assertTrue(objectMapper.readTree(checkOutRes.body()).has("workingMinutes"));

        // Attendance history scoped to EMPLOYEE includes employeeCode & department
        String todayStr = LocalDate.now().toString();
        HttpResponse<String> historyRes = get(
                "/api/v1/attendance/history?startDate=" + todayStr + "&endDate=" + todayStr,
                empToken
        );
        assertEquals(200, historyRes.statusCode());
        JsonNode historyArr = objectMapper.readTree(historyRes.body());
        assertEquals(1, historyArr.size());
        assertEquals(generatedCode, historyArr.get(0).get("employeeCode").asString());
        assertEquals("Platform Engineering", historyArr.get(0).get("department").asString());

        // HR_ADMIN triggers daily aggregation
        HttpResponse<String> aggRes = post("/api/v1/attendance/aggregate/" + todayStr, hrToken, Map.of());
        assertEquals(200, aggRes.statusCode());
        assertTrue(objectMapper.readTree(aggRes.body()).get("totalActiveEmployees").asInt() >= 1);

        // 7. Document pre-signed URL validation (valid PDF < 5 MB vs rejected oversized file)
        HttpResponse<String> validPresign = post("/api/v1/s3/documents/presigned-url", hrToken, Map.of(
                "fileName", "id-proof.pdf",
                "contentType", "application/pdf",
                "fileSizeBytes", 102400,
                "employeeId", employeeId
        ));
        assertEquals(200, validPresign.statusCode());
        assertTrue(objectMapper.readTree(validPresign.body()).has("uploadUrl"));

        HttpResponse<String> oversizedPresign = post("/api/v1/s3/documents/presigned-url", hrToken, Map.of(
                "fileName", "large.pdf",
                "contentType", "application/pdf",
                "fileSizeBytes", 6000000,
                "employeeId", employeeId
        ));
        assertEquals(400, oversizedPresign.statusCode());
    }

    private Role ensureRole(String name) {
        return roleRepository.findByName(name).orElseGet(() -> {
            Role role = new Role();
            role.setName(name);
            return roleRepository.save(role);
        });
    }

    private void ensureUser(String email, String rawPassword, String fullName, Role role) {
        if (userRepository.findByEmail(email).isEmpty()) {
            User user = new User();
            user.setEmail(email);
            user.setPassword(passwordEncoder.encode(rawPassword));
            user.setFullName(fullName);
            user.setRole(role);
            userRepository.save(user);
        }
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .GET();
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String token, Object body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> put(String path, String token, Object body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}