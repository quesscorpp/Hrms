package com.hrms.backend.service;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.OrganizationFeatureFlag;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.OrganizationFeatureFlagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FeatureFlagServiceTest {

    @Mock private OrganizationFeatureFlagRepository flagRepository;
    @Mock private AuditLogRepository auditLogRepository;

    private FeatureFlagService service;

    @BeforeEach
    void setUp() {
        service = new FeatureFlagService(flagRepository, auditLogRepository);
    }

    @Test
    void isEnabledAndEffectiveAndDetailedFlags() {
        assertTrue(service.isEnabled(null, "ASSETS"));
        assertTrue(service.isEnabled(1L, " "));

        OrganizationFeatureFlag assetsOff = new OrganizationFeatureFlag();
        assetsOff.setOrganizationId(1L);
        assetsOff.setFlagKey("ASSETS");
        assetsOff.setEnabled(false);

        OrganizationFeatureFlag customFlag = new OrganizationFeatureFlag();
        customFlag.setOrganizationId(1L);
        customFlag.setFlagKey("CUSTOM_BETA");
        customFlag.setEnabled(true);
        customFlag.setDescription("Beta toggle");

        when(flagRepository.findByOrganizationIdAndFlagKeyIgnoreCase(1L, "ASSETS")).thenReturn(Optional.of(assetsOff));
        assertFalse(service.isEnabled(1L, "ASSETS"));

        when(flagRepository.findByOrganizationIdOrderByFlagKeyAsc(1L)).thenReturn(List.of(assetsOff, customFlag));
        Map<String, Boolean> effective = service.getEffectiveFlags(1L);
        assertFalse(effective.get("ASSETS"));
        assertTrue(effective.get("EXPENSES"));
        assertTrue(effective.get("CUSTOM_BETA"));

        List<Object> detailed = service.getDetailedFlags(1L);
        assertEquals(FeatureFlagService.DEFAULT_FLAGS.size() + 1, detailed.size());

        Map<String, Object> item = service.toFlagItem(customFlag);
        assertEquals("CUSTOM_BETA", item.get("flagKey"));
        assertEquals(1L, item.get("organizationId"));
    }

    @Test
    void setFlag_createsUpdatesAndValidates() {
        assertThrows(ResponseStatusException.class, () -> service.setFlag(null, "ASSETS", true, null, "hr"));
        assertThrows(ResponseStatusException.class, () -> service.setFlag(1L, " ", true, null, "hr"));

        when(flagRepository.findByOrganizationIdAndFlagKeyIgnoreCase(1L, "EXPENSES")).thenReturn(Optional.empty());
        when(flagRepository.save(any(OrganizationFeatureFlag.class))).thenAnswer(inv -> {
            OrganizationFeatureFlag f = inv.getArgument(0);
            f.setId(9L);
            return f;
        });

        OrganizationFeatureFlag saved = service.setFlag(1L, "expenses", false, "Disable expenses", "admin@hrms.test");
        assertEquals("EXPENSES", saved.getFlagKey());
        assertFalse(saved.getEnabled());
        verify(auditLogRepository).save(any(AuditLog.class));
    }
}