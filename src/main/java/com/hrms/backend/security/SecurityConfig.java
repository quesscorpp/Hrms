package com.hrms.backend.security;

import com.hrms.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtRequestFilter jwtRequestFilter;
    private final ApiRateLimitFilter apiRateLimitFilter;

    @Value("${cors.allowed-origins:http://localhost:3000,http://localhost:5173}")
    private String allowedOrigins;

    @Value("${app.public-base-url:}")
    private String publicBaseUrl;

    @Autowired
    public SecurityConfig(JwtRequestFilter jwtRequestFilter, ApiRateLimitFilter apiRateLimitFilter) {
        this.jwtRequestFilter = jwtRequestFilter;
        this.apiRateLimitFilter = apiRateLimitFilter;
    }

    public SecurityConfig(JwtRequestFilter jwtRequestFilter) {
        this(jwtRequestFilter, null);
    }

    @Bean
    UserDetailsService userDetailsService(UserRepository userRepository) {
        return username -> {
            com.hrms.backend.entity.User user = userRepository.findByEmail(username)
                    .orElseThrow(() -> new UsernameNotFoundException("User not found in DB"));

            String roleName = user.getRole().getName();

            return new org.springframework.security.core.userdetails.User(
                    user.getEmail(),
                    user.getPassword(),
                    java.util.Collections.singletonList(
                            new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                    roleName.startsWith("ROLE_") ? roleName : "ROLE_" + roleName
                            )
                    )
            );
        };
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                        "/health", "/api/v1/health", "/api/v1/auth/**", "/error",
                        "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**"
                ).permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/organizations").hasRole("SUPER_ADMIN")

                // Public access for recruitment endpoints
                .requestMatchers(HttpMethod.GET, "/api/v1/recruitment/job-openings").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/recruitment/candidates").permitAll()

                // Attendance, Geofence & Regularization RBAC (N-02, N-03, N-05, S-02, S-04)
                .requestMatchers(HttpMethod.PUT, "/api/v1/attendance/geofence", "/api/v1/admin/geofence-config")
                    .hasAnyRole("HR_ADMIN", "SUPER_ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/v1/attendance/regularizations/*/hr-regularize")
                    .hasAnyRole("HR_ADMIN", "SUPER_ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/v1/attendance/aggregate", "/api/v1/attendance/aggregate/**")
                    .hasAnyRole("HR_ADMIN", "SUPER_ADMIN")
                .requestMatchers("/api/v1/attendance/**").authenticated()

                // Overtime RBAC (N-04, S-04)
                .requestMatchers("/api/v1/overtime/**").authenticated()

                // Employee Core RBAC (N-38, S-03, T-42 self-edit checked in EmployeeController)
                .requestMatchers(HttpMethod.POST, "/api/v1/employees", "/api/v1/employees/*/assign-shift")
                    .hasAnyRole("HR_ADMIN", "SUPER_ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/v1/employees/**")
                    .authenticated()
                .requestMatchers(HttpMethod.GET, "/api/v1/employees")
                    .hasAnyRole("HR_ADMIN", "FINANCE_ADMIN", "MANAGER", "SUPER_ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/v1/employees/**")
                    .authenticated()

                // Payroll & Payslip RBAC
                .requestMatchers(HttpMethod.PUT, "/api/v1/payroll/batches/*/approve", "/api/v1/payroll/batches/*/lock")
                    .hasAnyRole("FINANCE_ADMIN", "SUPER_ADMIN")
                .requestMatchers(
                        "/api/v1/payroll/draft/**",
                        "/api/v1/payroll/*/adjust",
                        "/api/v1/payroll/batches",
                        "/api/v1/payroll/batches/**",
                        "/api/v1/payroll/reconcile/**",
                        "/api/v1/payroll/audit-logs/**",
                        "/api/v1/payroll/process/**"
                ).hasAnyRole("HR_ADMIN", "FINANCE_ADMIN", "SUPER_ADMIN")
                .requestMatchers("/api/v1/payslips", "/api/v1/payslips/**")
                    .hasAnyRole("EMPLOYEE", "MANAGER", "HR_ADMIN", "FINANCE_ADMIN", "SUPER_ADMIN")

                .anyRequest().authenticated()
            )
            .addFilterBefore(jwtRequestFilter, UsernamePasswordAuthenticationFilter.class);

        if (apiRateLimitFilter != null) {
            http.addFilterBefore(apiRateLimitFilter, JwtRequestFilter.class);
        }

        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        List<String> origins = new ArrayList<>(
                Arrays.stream(allowedOrigins.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList()
        );
        if (publicBaseUrl != null && !publicBaseUrl.isBlank()) {
            String normalized = publicBaseUrl.trim().replaceAll("/+$", "");
            if (!origins.contains(normalized)) {
                origins.add(normalized);
            }
        }

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "X-Request-Id"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}