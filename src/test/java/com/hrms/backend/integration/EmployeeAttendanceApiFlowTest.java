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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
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

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:hrms-nbe1-api-flow;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.flyway.enabled=false",
                "app.storage.type=local"
        }
)
class EmployeeAttendanceApiFlowTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    private static final String HR_EMAIL = "hr.api.flow@hrms.test";
    private static final String HR_PASS = "HrFlow@123";
    private static final String EMP_EMAIL = "emp.api.flow@hrms.test";
    private static final String EMP_PASS = "EmpFlow@123";

    @BeforeEach
    void setupSequenceAndUsers() {
        jdbcTemplate.execute("CREATE SEQUENCE IF NOT EXISTS employee_code_seq START WITH 1 INCREMENT BY 1");
        Role hrRole = ensureRole("HR_ADMIN");
        Role empRole = ensureRole("EMPLOYEE");
        ensureUser(HR_EMAIL, HR_PASS, "HR Flow Admin", hrRole);
        ensureUser(EMP_EMAIL, EMP_PASS, "Flow Employee", empRole);
    }

    @Test
    void fullEmployeeAndAttendanceApiContractFlow() throws Exception {
        // Invalid login returns 401
        assertEquals(401, post("/api/v1/auth/login", null, Map.of(
                "email", HR_EMAIL,
                "password", "WrongPass@1"
        )).statusCode());

        // Login as HR_ADMIN
        HttpResponse<String> hrLogin = post("/api/v1/auth/login", null, Map.of(
                "email", HR_EMAIL,
                "password", HR_PASS
        ));
        assertEquals(200, hrLogin.statusCode());
        String hrToken = objectMapper.readTree(hrLogin.body()).get("token").asString();

        // Validation error contract: invalid PAN, phone, IFSC -> 400 with field errors
        HttpResponse<String> badEmp = post("/api/v1/employees", hrToken, Map.of(
                "firstName", "Bad",
                "lastName", "Input",
                "email", "bad.input@hrms.test",
                "phone", "12345",
                "panNumber", "INVALID",
                "ifscCode", "BAD"
        ));
        assertEquals(400, badEmp.statusCode());
        JsonNode badErrors = objectMapper.readTree(badEmp.body()).path("errors");
        assertTrue(badErrors.has("phone"));
        assertTrue(badErrors.has("panNumber"));
        assertTrue(badErrors.has("ifscCode"), badEmp.body());

        // Create Shift & Employee (auto-generated EMP### code)
        HttpResponse<String> shiftRes = post("/api/v1/shifts", hrToken, Map.of(
                "name", "API Flow Shift",
                "startTime", "09:00:00",
                "endTime", "18:00:00",
                "breakDurationMinutes", 60,
                "gracePeriodMinutes", 15,
                "weeklyOffDays", List.of("SUNDAY")
        ));
        assertEquals(201, shiftRes.statusCode());
        long shiftId = objectMapper.readTree(shiftRes.body()).get("id").asLong();

        Map<String, Object> empPayload = new LinkedHashMap<>();
        empPayload.put("firstName", "Ananya");
        empPayload.put("lastName", "Rao");
        empPayload.put("email", EMP_EMAIL);
        empPayload.put("phone", "9876543211");
        empPayload.put("dateOfBirth", "1997-08-20");
        empPayload.put("department", "Engineering");
        empPayload.put("designation", "Backend Engineer");
        empPayload.put("joiningDate", LocalDate.now().toString());
        empPayload.put("employmentType", "FULL_TIME");
        empPayload.put("panNumber", "ABCDE1234F");
        empPayload.put("ifscCode", "SBIN0001234");

        HttpResponse<String> createRes = post("/api/v1/employees", hrToken, empPayload);
        assertEquals(201, createRes.statusCode(), createRes.body());
        JsonNode created = objectMapper.readTree(createRes.body());
        long empId = created.get("id").asLong();
        String empCode = created.get("employeeCode").asString();
        assertTrue(empCode.matches("^EMP\\d{3,}$"));

        assertEquals(200, post("/api/v1/employees/" + empId + "/assign-shift", hrToken, Map.of("shiftId", shiftId)).statusCode());

        // Ensure password is set if POST /api/v1/employees overwrote/created the linked User password
        userRepository.findByEmail(EMP_EMAIL).ifPresent(u -> {
            u.setPassword(passwordEncoder.encode(EMP_PASS));
            userRepository.save(u);
        });

        // Login as EMPLOYEE & run check-in -> duplicate check-in (400) -> check-out -> history
        HttpResponse<String> empLoginRes = post("/api/v1/auth/login", null, Map.of(
                "email", EMP_EMAIL,
                "password", EMP_PASS
        ));
        assertEquals(200, empLoginRes.statusCode(), "Employee login failed: " + empLoginRes.body());
        String empToken = objectMapper.readTree(empLoginRes.body()).get("token").asString();

        assertEquals(403, get("/api/v1/employees", empToken).statusCode());
        assertEquals(200, get("/api/v1/employees/me", empToken).statusCode());

        assertEquals(201, post("/api/v1/attendance/check-in", empToken, Map.of("employeeId", empId)).statusCode());
        assertEquals(400, post("/api/v1/attendance/check-in", empToken, Map.of("employeeId", empId)).statusCode());
        assertEquals(200, post("/api/v1/attendance/check-out", empToken, Map.of("employeeId", empId)).statusCode());

        String today = LocalDate.now().toString();
        HttpResponse<String> histRes = get("/api/v1/attendance/history?startDate=" + today + "&endDate=" + today, empToken);
        assertEquals(200, histRes.statusCode());
        JsonNode hist = objectMapper.readTree(histRes.body());
        assertEquals(1, hist.size());
        assertEquals(empCode, hist.get(0).get("employeeCode").asString());

        // HR triggers daily aggregation
        HttpResponse<String> aggRes = post("/api/v1/attendance/aggregate/" + today, hrToken, Map.of());
        assertEquals(200, aggRes.statusCode());
        assertTrue(objectMapper.readTree(aggRes.body()).has("skippedNonWorking"));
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
}