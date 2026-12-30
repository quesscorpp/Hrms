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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock private JwtUtil jwtUtil;
    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private TokenBlacklistService tokenBlacklistService;
    @Mock private RoleRepository roleRepository;
    @Mock private EmailService emailService;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private OrganizationRepository organizationRepository;

    private AuthController controller;

    @BeforeEach
    void setUp() {
        controller = new AuthController(
                jwtUtil, userRepository, passwordEncoder, tokenBlacklistService,
                roleRepository, emailService, employeeRepository, organizationRepository);
        ReflectionTestUtils.setField(controller, "frontendUrl", "http://localhost:3000");
    }

    private User activeUser(String email, String roleName) {
        Role role = new Role();
        role.setName(roleName);
        Organization org = new Organization();
        org.setId(1L);
        org.setName("Acme Corp");

        User u = new User();
        u.setId(10L);
        u.setEmail(email);
        u.setPassword("HASH");
        u.setFullName("Varma N");
        u.setRole(role);
        u.setOrganization(org);
        u.setActive(true);
        return u;
    }

    @Test
    void login_successInactiveAndInvalid() {
        User user = activeUser("varma@hrms.test", "HR_ADMIN");
        when(userRepository.findByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret", "HASH")).thenReturn(true);
        when(jwtUtil.generateToken("varma@hrms.test")).thenReturn("jwt-token-1");
        when(jwtUtil.getExpirationMinutes()).thenReturn(60L);
        when(jwtUtil.extractExpiration("jwt-token-1")).thenReturn(Date.from(Instant.now().plusSeconds(3600)));

        Employee emp = new Employee();
        emp.setId(5L);
        when(employeeRepository.findFirstByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.of(emp));

        ResponseEntity<?> ok = controller.login(Map.of("email", "varma@hrms.test", "password", "secret"));
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertEquals("jwt-token-1", ((Map<?, ?>) ok.getBody()).get("token"));

        user.setActive(false);
        ResponseEntity<?> forbidden = controller.login(Map.of("email", "varma@hrms.test", "password", "secret"));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

        when(passwordEncoder.matches("wrong", "HASH")).thenReturn(false);
        ResponseEntity<?> unauth = controller.login(Map.of("email", "varma@hrms.test", "password", "wrong"));
        assertEquals(HttpStatus.UNAUTHORIZED, unauth.getStatusCode());
    }

    @Test
    void refreshToken_successAndErrorBranches() {
        HttpServletRequest reqNoHeader = mock(HttpServletRequest.class);
        assertEquals(HttpStatus.UNAUTHORIZED, controller.refreshToken(reqNoHeader, null, Map.of()).getStatusCode());

        HttpServletRequest reqWithHeader = mock(HttpServletRequest.class);
        when(reqWithHeader.getHeader("Authorization")).thenReturn("Bearer old-jwt");
        assertEquals(HttpStatus.UNAUTHORIZED, controller.refreshToken(reqWithHeader, null, null).getStatusCode());

        Authentication auth = new UsernamePasswordAuthenticationToken("varma@hrms.test", "pw", List.of());
        when(jwtUtil.isTokenExpired("old-jwt")).thenReturn(true);
        assertEquals(HttpStatus.UNAUTHORIZED, controller.refreshToken(reqWithHeader, auth, null).getStatusCode());

        User user = activeUser("varma@hrms.test", "EMPLOYEE");
        when(jwtUtil.isTokenExpired("old-jwt")).thenReturn(false);
        when(jwtUtil.extractUsername("old-jwt")).thenReturn("varma@hrms.test");
        when(userRepository.findByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.of(user));
        when(jwtUtil.generateToken("varma@hrms.test")).thenReturn("new-jwt");
        when(jwtUtil.getExpirationMinutes()).thenReturn(60L);
        when(jwtUtil.extractExpiration("new-jwt")).thenReturn(Date.from(Instant.now().plusSeconds(3600)));
        when(employeeRepository.findFirstByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.empty());

        ResponseEntity<?> refreshed = controller.refreshToken(reqWithHeader, auth, null);
        assertEquals(HttpStatus.OK, refreshed.getStatusCode());
        assertEquals("new-jwt", ((Map<?, ?>) refreshed.getBody()).get("token"));
    }

    @Test
    void signupLogoutAndPasswordResetFlows() {
        assertEquals(HttpStatus.BAD_REQUEST, controller.signup(Map.of()).getStatusCode());

        when(userRepository.findByEmail("new@hrms.test")).thenReturn(Optional.of(new User()));
        assertEquals(HttpStatus.CONFLICT, controller.signup(Map.of(
                "email", "new@hrms.test", "password", "pw123", "companyName", "Acme")).getStatusCode());

        when(userRepository.findByEmail("fresh@hrms.test")).thenReturn(Optional.empty());
        when(organizationRepository.findByNameIgnoreCase("Acme")).thenReturn(Optional.empty());
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> {
            Organization o = inv.getArgument(0);
            o.setId(2L);
            return o;
        });
        Role empRole = new Role();
        empRole.setName("EMPLOYEE");
        when(roleRepository.findByName("EMPLOYEE")).thenReturn(Optional.of(empRole));
        when(passwordEncoder.encode("pw123")).thenReturn("ENC_PW");
        when(employeeRepository.findFirstByEmailIgnoreCase("fresh@hrms.test")).thenReturn(Optional.empty());
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> {
            Employee e = inv.getArgument(0);
            e.setId(100L);
            return e;
        });

        ResponseEntity<?> signedUp = controller.signup(Map.of(
                "email", "fresh@hrms.test", "password", "pw123",
                "fullName", "Fresh User", "companyName", "Acme"));
        assertEquals(HttpStatus.OK, signedUp.getStatusCode());
        assertEquals(Boolean.TRUE, ((Map<?, ?>) signedUp.getBody()).get("employeeLinked"));
        assertEquals(100L, ((Map<?, ?>) signedUp.getBody()).get("employeeId"));
        verify(employeeRepository).save(any(Employee.class));

        HttpServletRequest logoutReq = mock(HttpServletRequest.class);
        assertEquals(HttpStatus.BAD_REQUEST, controller.logout(logoutReq).getStatusCode());

        when(logoutReq.getHeader("Authorization")).thenReturn("Bearer tok-123");
        assertEquals(HttpStatus.OK, controller.logout(logoutReq).getStatusCode());
        verify(tokenBlacklistService).blacklistToken("tok-123");

        assertEquals(HttpStatus.BAD_REQUEST, controller.forgotPassword(Map.of()).getStatusCode());
        when(userRepository.findByEmail("missing@hrms.test")).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.forgotPassword(Map.of("email", "missing@hrms.test")).getStatusCode());

        User user = activeUser("fresh@hrms.test", "EMPLOYEE");
        when(userRepository.findByEmail("fresh@hrms.test")).thenReturn(Optional.of(user));
        assertEquals(HttpStatus.OK, controller.forgotPassword(Map.of("email", "fresh@hrms.test")).getStatusCode());
        verify(emailService).sendTemplatedEmail(eq("fresh@hrms.test"), eq("PasswordResetTemplate"), anyString());

        assertEquals(HttpStatus.BAD_REQUEST, controller.resetPassword(Map.of()).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST,
                controller.resetPassword(Map.of("token", "bad-token", "newPassword", "newPw")).getStatusCode());
    }
}