package com.hrms.backend.controller;

import com.hrms.backend.entity.Attendance;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.entity.TimeRegularizationRequest;
import com.hrms.backend.repository.AttendanceBreakRepository;
import com.hrms.backend.repository.AttendanceRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.service.AttendanceAggregationService;
import com.hrms.backend.service.AttendanceCalculationService;
import com.hrms.backend.service.GeofenceValidationService;
import com.hrms.backend.service.OvertimeService;
import com.hrms.backend.service.S3Service;
import com.hrms.backend.service.TimeRegularizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceAndRegularizationMultipartTest {

    @Mock private AttendanceRepository attendanceRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private AttendanceCalculationService calculationService;
    @Mock private AttendanceAggregationService attendanceAggregationService;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private GeofenceValidationService geofenceValidationService;
    @Mock private AttendanceBreakRepository attendanceBreakRepository;
    @Mock private OvertimeService overtimeService;
    @Mock private TimeRegularizationService regularizationService;
    @Mock private S3Service s3Service;

    private AttendanceController attendanceController;
    private TimeRegularizationController regularizationController;
    private Employee employee;
    private Authentication empAuth;

    @BeforeEach
    void setUp() {
        attendanceController = new AttendanceController(
                attendanceRepository,
                employeeRepository,
                calculationService,
                attendanceAggregationService,
                redisTemplate,
                geofenceValidationService,
                attendanceBreakRepository,
                overtimeService,
                s3Service);

        regularizationController = new TimeRegularizationController(regularizationService, s3Service);

        Organization org = new Organization();
        org.setId(1L);

        Shift shift = new Shift();
        shift.setId(1L);

        employee = new Employee();
        employee.setId(29L);
        employee.setOrganization(org);
        employee.setShift(shift);

        empAuth = new UsernamePasswordAuthenticationToken("rakesh@hrms.test", "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
    }

    @Test
    void checkInMultipart_uploadsSelfieAndCreatesAttendance() throws Exception {
        MockMultipartFile selfie = new MockMultipartFile(
                "selfie", "selfie.jpg", "image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});

        when(s3Service.uploadFile(eq(selfie), eq("attendance-selfies/")))
                .thenReturn("https://bucket.s3.ap-south-1.amazonaws.com/attendance-selfies/test.jpg");
        when(employeeRepository.findById(29L)).thenReturn(Optional.of(employee));
        when(attendanceRepository.findByEmployeeIdAndAttendanceDate(eq(29L), any(LocalDate.class)))
                .thenReturn(Optional.empty());
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> {
            Attendance a = inv.getArgument(0);
            a.setStatus("PRESENT");
            a.setLateMinutes(0L);
            return a;
        });

        ResponseEntity<?> response = attendanceController.checkInMultipart(
                29L, 17.4482, 78.3915, "web-dev-01",
                null, null, null, null, null, null, selfie);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        ArgumentCaptor<Attendance> captor = ArgumentCaptor.forClass(Attendance.class);
        verify(attendanceRepository).save(captor.capture());
        assertEquals("https://bucket.s3.ap-south-1.amazonaws.com/attendance-selfies/test.jpg",
                captor.getValue().getLivenessSelfieUrl());
        assertTrue(Boolean.TRUE.equals(captor.getValue().getLivenessVerified()));
        assertEquals("web-dev-01", captor.getValue().getDeviceId());
    }

    @Test
    void checkInMultipart_rejectsUnsupportedSelfieType() {
        MockMultipartFile badFile = new MockMultipartFile(
                "selfie", "malware.exe", "application/octet-stream", "bad".getBytes());

        ResponseEntity<?> response = attendanceController.checkInMultipart(
                29L, 17.4482, 78.3915, "web-dev-01",
                null, null, null, null, null, null, badFile);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(attendanceRepository);
    }

    @Test
    void submitRegularizationMultipart_uploadsProofAndHandlesBlankOptionalTimes() throws Exception {
        MockMultipartFile proof = new MockMultipartFile(
                "proof", "receipt.pdf", "application/pdf", "%PDF-1.4".getBytes());

        when(s3Service.uploadFile(eq(proof), eq("regularization-proofs/")))
                .thenReturn("https://bucket.s3.ap-south-1.amazonaws.com/regularization-proofs/receipt.pdf");
        when(regularizationService.submitRequest(any(TimeRegularizationRequest.class), eq(empAuth)))
                .thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<TimeRegularizationRequest> response = regularizationController.submitMultipart(
                29L, "2026-12-16", null, "CHECK_IN",
                "", "09:15", "", "Forgot punch at gate",
                null, proof, null, empAuth);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        TimeRegularizationRequest saved = response.getBody();
        assertNotNull(saved);
        assertEquals(29L, saved.getEmployeeId());
        assertEquals(LocalDate.of(2026, 12, 16), saved.getAttendanceDate());
        assertEquals("CHECK_IN", saved.getMissedType());
        assertEquals(LocalTime.of(9, 15), saved.getRequestedCheckIn());
        assertNull(saved.getRequestedCheckOut());
        assertEquals("https://bucket.s3.ap-south-1.amazonaws.com/regularization-proofs/receipt.pdf",
                saved.getProofUrl());
    }

    @Test
    void submitRegularizationMultipart_rejectsInvalidProofType() {
        MockMultipartFile badProof = new MockMultipartFile(
                "proof", "notes.txt", "text/plain", "hello".getBytes());

        assertThrows(ResponseStatusException.class, () -> regularizationController.submitMultipart(
                29L, "2026-12-16", null, "CHECK_IN",
                null, "09:15", null, "Forgot punch",
                null, badProof, null, empAuth));
        verifyNoInteractions(regularizationService);
    }
}