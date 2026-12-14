package com.hrms.backend.audit;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuditMutationAspectTest {

    @Test
    void sanitizeAndSerializeRedactsAllPiiFields() {
        AuditLogRepository repo = mock(AuditLogRepository.class);
        AuditMutationAspect aspect = new AuditMutationAspect(repo);

        String samplePan = "ABCDE1234F";
        String sampleGovId = "SAMPLE-ID-0001";
        String samplePhone = "9876543210";
        String sampleAccount = "999888777666";

        Employee emp = new Employee();
        emp.setId(42L);
        emp.setEmployeeCode("EMP042");
        emp.setFirstName("Kiran");
        emp.setLastName("Varma");
        emp.setPanNumber(samplePan);
        emp.setAadhaarNumber(sampleGovId);
        emp.setPhone(samplePhone);
        emp.setBankAccountNumber(sampleAccount);

        String serialized = aspect.sanitizeAndSerialize(emp);

        assertNotNull(serialized);
        assertFalse(serialized.contains(samplePan), "PAN must be redacted");
        assertFalse(serialized.contains(sampleGovId), "National ID must be redacted");
        assertFalse(serialized.contains(samplePhone), "Phone must be redacted");
        assertFalse(serialized.contains(sampleAccount), "Bank account must be redacted");
        assertTrue(serialized.contains("***REDACTED***"));
        assertTrue(serialized.contains("EMP042"));
    }

    @Test
    void auditLogCapturesUserIdTimestampEntityIdOldAndNewValues() {
        AuditLog log = new AuditLog(
                "ATTENDANCE_REGULARIZED",
                "Attendance",
                101L,
                "hr.admin@company.com",
                "Regularized missed punch",
                "{\"status\":\"INCOMPLETE\",\"checkOutTime\":null}",
                "{\"status\":\"PRESENT\",\"checkOutTime\":\"18:00:00\",\"isRegularized\":true}"
        );

        assertEquals("hr.admin@company.com", log.getUserId());
        assertNotNull(log.getTimestamp());
        assertEquals(101L, log.getEntityId());
        assertTrue(log.getPreviousValue().contains("INCOMPLETE"));
        assertTrue(log.getNewValue().contains("PRESENT"));
    }
}