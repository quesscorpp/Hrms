package com.hrms.backend.controller;

import com.hrms.backend.entity.OrganizationFeatureFlag;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.service.FeatureFlagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FeatureFlagControllerTest {

    @Mock private FeatureFlagService featureFlagService;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private JdbcTemplate jdbcTemplate;

    private FeatureFlagController controller;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        controller = new FeatureFlagController(featureFlagService, employeeRepository, jdbcTemplate);
        auth = new UsernamePasswordAuthenticationToken("varma@hrms.test", "pw", List.of());
    }

    @Test
    void getFlags_checkFlag_getMyOrgFlags_andUpdateFlag() {
        when(featureFlagService.getEffectiveFlags(1L)).thenReturn(Map.of("ASSETS", true));
        ResponseEntity<?> getResp = controller.getFlags(1L);
        assertEquals(HttpStatus.OK, getResp.getStatusCode());

        when(featureFlagService.isEnabled(1L, "assets")).thenReturn(true);
        ResponseEntity<?> checkResp = controller.checkFlag(1L, "assets");
        assertEquals(HttpStatus.OK, checkResp.getStatusCode());

        when(employeeRepository.findFirstByEmailIgnoreCase("varma@hrms.test")).thenReturn(Optional.empty());
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), eq("varma@hrms.test"))).thenReturn(2L);
        when(featureFlagService.getEffectiveFlags(2L)).thenReturn(Map.of("ASSETS", true));
        when(featureFlagService.getDetailedFlags(2L)).thenReturn(List.of());
        ResponseEntity<?> meResp = controller.getMyOrganizationFlags(auth);
        assertEquals(HttpStatus.OK, meResp.getStatusCode());

        assertEquals(HttpStatus.BAD_REQUEST, controller.updateFlag(1L, "ASSETS", Map.of(), auth).getStatusCode());

        OrganizationFeatureFlag updated = new OrganizationFeatureFlag();
        updated.setFlagKey("ASSETS");
        updated.setEnabled(false);
        when(featureFlagService.setFlag(1L, "ASSETS", false, "Off", "varma@hrms.test")).thenReturn(updated);

        ResponseEntity<?> updResp = controller.updateFlag(
                1L, "ASSETS", Map.of("enabled", false, "description", "Off"), auth);
        assertEquals(HttpStatus.OK, updResp.getStatusCode());
    }
}