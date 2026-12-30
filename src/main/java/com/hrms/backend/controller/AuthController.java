package com.hrms.backend.controller;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.repository.RoleRepository;
import com.hrms.backend.repository.UserRepository;
import com.hrms.backend.security.JwtUtil;
import com.hrms.backend.service.EmailService;
import com.hrms.backend.service.TokenBlacklistService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private static final long FORGOT_PASSWORD_COOLDOWN_SECONDS = 60L;

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenBlacklistService tokenBlacklistService;
    private final RoleRepository roleRepository;
    private final EmailService emailService;
    private final EmployeeRepository employeeRepository;
    private final OrganizationRepository organizationRepository;

    @Value("${app.frontend-url:http://localhost:3000}")
    private String frontendUrl;

    private final Map<String, ResetTokenData> resetTokens = new ConcurrentHashMap<>();
    private final Map<String, Instant> forgotPasswordLastRequestAt = new ConcurrentHashMap<>();

    private record ResetTokenData(String email, Instant expiresAt) {}

    public AuthController(JwtUtil jwtUtil, UserRepository userRepository,
                          PasswordEncoder passwordEncoder, TokenBlacklistService tokenBlacklistService,
                          RoleRepository roleRepository, EmailService emailService,
                          EmployeeRepository employeeRepository,
                          OrganizationRepository organizationRepository) {
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenBlacklistService = tokenBlacklistService;
        this.roleRepository = roleRepository;
        this.emailService = emailService;
        this.employeeRepository = employeeRepository;
        this.organizationRepository = organizationRepository;
    }

    @PostMapping("/login")
    @Transactional(readOnly = true)
    public ResponseEntity<?> login(@RequestBody Map<String, String> credentials) {
        String email = credentials.get("email");
        String password = credentials.get("password");
        Map<String, Object> response = new HashMap<>();

        Optional<User> userOptional = email != null
                ? userRepository.findByEmailIgnoreCase(email.trim())
                : Optional.empty();

        if (userOptional.isPresent() && passwordEncoder.matches(password, userOptional.get().getPassword())) {
            User user = userOptional.get();
            if (Boolean.FALSE.equals(user.getActive())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                        "status", 403,
                        "error", "Forbidden",
                        "message", "Your account has been deactivated. Contact HR."
                ));
            }
            return ResponseEntity.ok(buildAuthPayload(user));
        } else {
            response.put("status", 401);
            response.put("error", "Unauthorized");
            response.put("message", "Invalid email or password");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }
    }

    /**
     * S-01: Issue a fresh JWT before the current token expires.
     * Accepts Authorization: Bearer <currentToken> (recommended) or body { "token": "<currentToken>" }.
     */
    @PostMapping("/refresh")
    @Transactional(readOnly = true)
    public ResponseEntity<?> refreshToken(HttpServletRequest request,
                                          Authentication authentication,
                                          @RequestBody(required = false) Map<String, String> body) {
        String authHeader = request.getHeader("Authorization");
        boolean headerPresent = authHeader != null && authHeader.startsWith("Bearer ");
        String rawToken = headerPresent ? authHeader.substring(7).trim() : null;

        if ((rawToken == null || rawToken.isBlank()) && body != null) {
            if (body.get("token") != null && !body.get("token").isBlank()) {
                rawToken = body.get("token").trim();
            } else if (body.get("refreshToken") != null && !body.get("refreshToken").isBlank()) {
                rawToken = body.get("refreshToken").trim();
            }
        }

        if (rawToken == null || rawToken.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "status", 401,
                    "error", "Unauthorized",
                    "message", "Authorization Bearer token is required to refresh session"
            ));
        }

        // If header was sent, JwtRequestFilter already checked signature, expiry, and blacklist
        if (headerPresent && (authentication == null || !authentication.isAuthenticated())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "status", 401,
                    "error", "Unauthorized",
                    "message", "Session token is invalid, expired, or logged out. Please log in again."
            ));
        }

        if (tokenBlacklistService.isTokenBlacklisted(rawToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "status", 401,
                    "error", "Unauthorized",
                    "message", "Session token has been logged out. Please log in again."
            ));
        }

        String email;
        try {
            if (Boolean.TRUE.equals(jwtUtil.isTokenExpired(rawToken))) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                        "status", 401,
                        "error", "Unauthorized",
                        "message", "Token has expired. Please log in again."
                ));
            }
            email = jwtUtil.extractUsername(rawToken);
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "status", 401,
                    "error", "Unauthorized",
                    "message", "Invalid token. Please log in again."
            ));
        }

        Optional<User> userOptional = email != null
                ? userRepository.findByEmailIgnoreCase(email.trim())
                : Optional.empty();
        if (userOptional.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "status", 401,
                    "error", "Unauthorized",
                    "message", "Account not found. Please log in again."
            ));
        }

        User user = userOptional.get();
        if (Boolean.FALSE.equals(user.getActive())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "status", 403,
                    "error", "Forbidden",
                    "message", "Your account has been deactivated. Contact HR."
            ));
        }

        return ResponseEntity.ok(buildAuthPayload(user));
    }

    private Map<String, Object> buildAuthPayload(User user) {
        String token = jwtUtil.generateToken(user.getEmail());
        String roleName = user.getRole().getName();
        long expiresInMinutes = jwtUtil.getExpirationMinutes();
        Instant expiresAt = jwtUtil.extractExpiration(token).toInstant();

        Optional<Employee> linkedEmployee = employeeRepository.findFirstByEmailIgnoreCase(user.getEmail());
        Long employeeId = linkedEmployee.map(Employee::getId).orElse(null);
        boolean employeeLinked = employeeId != null;

        Organization org = user.getOrganization() != null
                ? user.getOrganization()
                : linkedEmployee.map(Employee::getOrganization).orElse(null);
        String companyName = org != null ? org.getName() : null;
        Long organizationId = org != null ? org.getId() : null;

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("token", token);
        response.put("expiresInMinutes", expiresInMinutes);
        response.put("expiresAt", expiresAt.toString());
        response.put("role", roleName);
        response.put("employeeId", employeeId);
        response.put("employeeLinked", employeeLinked);

        Map<String, Object> userData = new LinkedHashMap<>();
        userData.put("id", user.getId());
        userData.put("email", user.getEmail());
        userData.put("role", roleName);
        userData.put("fullName", user.getFullName());
        userData.put("employeeId", employeeId);
        userData.put("employeeLinked", employeeLinked);
        userData.put("companyName", companyName);
        userData.put("organizationId", organizationId);
        response.put("user", userData);
        return response;
    }

    @PostMapping("/signup")
    @Transactional
    public ResponseEntity<?> signup(@RequestBody Map<String, String> userData) {
        String email = userData.get("email") != null ? userData.get("email").trim() : "";
        String password = userData.get("password") != null ? userData.get("password") : "";
        String fullName = userData.get("fullName") != null ? userData.get("fullName").trim() : "";
        String companyName = userData.get("companyName") != null ? userData.get("companyName").trim() : "";

        Map<String, List<String>> fieldErrors = new LinkedHashMap<>();
        if (email.isEmpty()) {
            fieldErrors.put("email", List.of("Email is required"));
        }
        if (password.isEmpty()) {
            fieldErrors.put("password", List.of("Password is required"));
        }
        if (companyName.isEmpty()) {
            fieldErrors.put("companyName", List.of("Company name is required"));
        }
        if (!fieldErrors.isEmpty()) {
            Map<String, Object> errorResponse = new LinkedHashMap<>();
            errorResponse.put("message", "Validation failed");
            errorResponse.put("errors", fieldErrors);
            return ResponseEntity.badRequest().body(errorResponse);
        }

        if (findUserByEmailCaseInsensitive(email).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Email already registered"));
        }

        Organization organization = organizationRepository.findByNameIgnoreCase(companyName)
                .orElseGet(() -> {
                    Organization created = new Organization();
                    created.setName(companyName);
                    created.setContactEmail(email);
                    return organizationRepository.save(created);
                });

        User newUser = new User();
        newUser.setEmail(email);
        newUser.setPassword(passwordEncoder.encode(password));
        newUser.setFullName(fullName);
        newUser.setOrganization(organization);

        Role role = roleRepository.findByName("EMPLOYEE")
                .orElseThrow(() -> new RuntimeException("Role not found in database: EMPLOYEE"));
        newUser.setRole(role);

        userRepository.save(newUser);

        Employee linkedEmployee = employeeRepository.findFirstByEmailIgnoreCase(email)
                .orElseGet(() -> {
                    String displayName = fullName.isEmpty() ? email.split("@")[0] : fullName;
                    int spaceIdx = displayName.indexOf(' ');
                    String firstName = spaceIdx > 0 ? displayName.substring(0, spaceIdx).trim() : displayName;
                    String lastName = spaceIdx > 0 ? displayName.substring(spaceIdx + 1).trim() : "Employee";
                    if (lastName.isEmpty()) {
                        lastName = "Employee";
                    }

                    Employee emp = new Employee();
                    emp.setOrganization(organization);
                    emp.setEmployeeCode("EMP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
                    emp.setFirstName(firstName);
                    emp.setLastName(lastName);
                    emp.setEmail(email);
                    emp.setStatus("ACTIVE");
                    Employee saved = employeeRepository.save(emp);
                    return saved != null ? saved : emp;
                });

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("message", "User registered successfully");
        response.put("role", role.getName());
        response.put("companyName", organization.getName());
        response.put("organizationId", organization.getId());
        response.put("employeeId", linkedEmployee.getId());
        response.put("employeeLinked", true);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletRequest request) {
        Map<String, String> response = new HashMap<>();
        String authHeader = request.getHeader("Authorization");

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            if (!token.isEmpty()) {
                tokenBlacklistService.blacklistToken(token);
            }
            response.put("message", "Logged out successfully.");
            return ResponseEntity.ok(response);
        }

        response.put("message", "No Authorization header found");
        return ResponseEntity.badRequest().body(response);
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody Map<String, String> request) {
        String email = request.get("email");
        Map<String, String> response = new HashMap<>();

        if (email == null || email.isBlank()) {
            response.put("message", "Email is required");
            return ResponseEntity.badRequest().body(response);
        }

        String trimmedEmail = email.trim();
        Optional<User> userOptional = findUserByEmailCaseInsensitive(trimmedEmail);
        if (userOptional.isEmpty()) {
            response.put("message", "No account found with email: " + email);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        }

        String canonicalEmail = userOptional.get().getEmail();
        String rateLimitKey = canonicalEmail.trim().toLowerCase(Locale.ROOT);
        Instant now = Instant.now();
        final long[] waitSecondsHolder = new long[]{-1L};
        forgotPasswordLastRequestAt.compute(rateLimitKey, (k, lastAt) -> {
            if (lastAt != null) {
                Instant unlockAt = lastAt.plusSeconds(FORGOT_PASSWORD_COOLDOWN_SECONDS);
                if (now.isBefore(unlockAt)) {
                    long remainingMillis = Duration.between(now, unlockAt).toMillis();
                    waitSecondsHolder[0] = Math.max(
                            1L,
                            Math.min(FORGOT_PASSWORD_COOLDOWN_SECONDS, (remainingMillis + 999L) / 1000L)
                    );
                    return lastAt;
                }
            }
            return now;
        });

        if (waitSecondsHolder[0] >= 0) {
            long waitSeconds = waitSecondsHolder[0];
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(waitSeconds))
                    .body(Map.of(
                            "success", false,
                            "errorCode", "TOO_MANY_REQUESTS",
                            "message", "Please wait " + waitSeconds + " seconds before requesting another password reset"
                    ));
        }

        String token = UUID.randomUUID().toString();
        resetTokens.put(token, new ResetTokenData(canonicalEmail, Instant.now().plus(15, ChronoUnit.MINUTES)));

        String normalizedBase = (frontendUrl != null && !frontendUrl.isBlank())
                ? frontendUrl.trim().replaceAll("/+$", "")
                : "http://localhost:3000";
        String resetLink = normalizedBase + "/reset-password?token=" + token;

        log.info("==========================================================");
        log.info("PASSWORD RESET REQUESTED FOR: {}", canonicalEmail);
        log.info("RESET LINK: {}", resetLink);
        log.info("TOKEN (expires in 15 mins): {}", token);
        log.info("==========================================================");

        String templateData = "{\"resetLink\":\"" + resetLink + "\"}";
        String sesRecipientEmail = canonicalEmail != null
                ? canonicalEmail.trim().toLowerCase(Locale.ROOT)
                : trimmedEmail.toLowerCase(Locale.ROOT);
        emailService.sendTemplatedEmail(sesRecipientEmail, "PasswordResetTemplate", templateData);

        response.put("message", "Password reset link sent to " + canonicalEmail);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody Map<String, String> request) {
        String token = request.get("token");
        String newPassword = request.get("newPassword");
        Map<String, String> response = new HashMap<>();

        if (token == null || token.isBlank() || newPassword == null || newPassword.isBlank()) {
            response.put("message", "Both token and newPassword are required");
            return ResponseEntity.badRequest().body(response);
        }

        ResetTokenData tokenData = resetTokens.get(token);
        if (tokenData == null || Instant.now().isAfter(tokenData.expiresAt())) {
            resetTokens.remove(token);
            response.put("message", "Invalid or expired reset token");
            return ResponseEntity.badRequest().body(response);
        }

        User user = findUserByEmailCaseInsensitive(tokenData.email())
                .orElseThrow(() -> new RuntimeException("User not found"));

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        resetTokens.remove(token);

        response.put("message", "Password has been reset successfully");
        return ResponseEntity.ok(response);
    }

    private Optional<User> findUserByEmailCaseInsensitive(String email) {
        Optional<User> exact = userRepository.findByEmail(email);
        return exact.isPresent() ? exact : userRepository.findByEmailIgnoreCase(email);
    }
}