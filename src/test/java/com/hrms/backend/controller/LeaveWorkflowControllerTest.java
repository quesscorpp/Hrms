package com.hrms.backend.controller;

import com.hrms.backend.entity.*;
import com.hrms.backend.repository.*;
import com.hrms.backend.service.AuditTrailService;
import com.hrms.backend.service.EmailNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

import java.net.URL;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LeaveWorkflowControllerTest {

    @Mock private LeaveRequestRepository leaveRequestRepository;
    @Mock private LeaveBalanceRepository leaveBalanceRepository;
    @Mock private LeavePolicyRepository leavePolicyRepository;
    @Mock private AuditTrailService auditTrailService;
    @Mock private UserRepository userRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private HolidayRepository holidayRepository;
    @Mock private EmailNotificationService emailService;
    @Mock private S3Presigner s3Presigner;
    @Mock private PresignedGetObjectRequest presignedGetObjectRequest;

    private LeaveWorkflowController controller;
    private Authentication hrAuth;
    private Authentication mgrAuth;
    private Authentication empAuth;

    @BeforeEach
    void setUp() {
        controller = new LeaveWorkflowController(
                leaveRequestRepository,
                leaveBalanceRepository,
                leavePolicyRepository,
                auditTrailService,
                userRepository,
                employeeRepository,
                holidayRepository,
                emailService,
                s3Presigner,
                "local-test-bucket",
                "local"
        );
        hrAuth = new UsernamePasswordAuthenticationToken("hr@hrms.test", "pw", List.of());
        mgrAuth = new UsernamePasswordAuthenticationToken("mgr@hrms.test", "pw", List.of());
        empAuth = new UsernamePasswordAuthenticationToken("emp@hrms.test", "pw", List.of());
    }

    private void stubRole(String email, String roleName) {
        Role role = new Role();
        role.setName(roleName);
        User user = new User();
        user.setEmail(email);
        user.setRole(role);
        when(userRepository.findByEmailIgnoreCase(email)).thenReturn(Optional.of(user));
    }

    private Employee employee(Long id, String email, String code, Long orgId, String manager) {
        Employee emp = new Employee();
        emp.setId(id);
        emp.setEmail(email);
        emp.setEmployeeCode(code);
        emp.setFirstName("First" + id);
        emp.setLastName("Last" + id);
        emp.setReportingManager(manager);
        if (orgId != null) {
            Organization org = new Organization();
            org.setId(orgId);
            emp.setOrganization(org);
        }
        return emp;
    }

    @Test
    void applyForLeave_validationAndHappyPath() {
        LeaveRequest invalid = new LeaveRequest();
        assertEquals(HttpStatus.BAD_REQUEST, controller.applyForLeave(invalid, null).getStatusCode());

        LeaveRequest reversedDates = new LeaveRequest();
        reversedDates.setEmployeeId(1L);
        reversedDates.setLeaveType("CASUAL");
        reversedDates.setStartDate(LocalDate.of(2026, 12, 20));
        reversedDates.setEndDate(LocalDate.of(2026, 12, 18));
        assertEquals(HttpStatus.BAD_REQUEST, controller.applyForLeave(reversedDates, empAuth).getStatusCode());

        LeavePolicy sickPolicy = new LeavePolicy();
        sickPolicy.setLeaveType("SICK");
        sickPolicy.setRequiresAttachment(true);
        when(leavePolicyRepository.findByLeaveTypeIgnoreCase("SICK")).thenReturn(Optional.of(sickPolicy));

        LeaveRequest missingCert = new LeaveRequest();
        missingCert.setEmployeeId(1L);
        missingCert.setLeaveType("sick");
        missingCert.setStartDate(LocalDate.of(2026, 12, 18));
        missingCert.setEndDate(LocalDate.of(2026, 12, 18));
        assertEquals(HttpStatus.BAD_REQUEST, controller.applyForLeave(missingCert, empAuth).getStatusCode());

        when(leavePolicyRepository.findByLeaveTypeIgnoreCase("CASUAL")).thenReturn(Optional.empty());
        Employee emp = employee(1L, "emp@hrms.test", "E001", 5L, null);
        when(employeeRepository.findById(1L)).thenReturn(Optional.of(emp));
        Holiday holiday = new Holiday();
        holiday.setHolidayDate(LocalDate.of(2026, 12, 18));
        when(holidayRepository.findByOrganization_IdAndHolidayDateBetweenAndActiveTrue(
                5L, LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 19)))
                .thenReturn(List.of(holiday));
        when(leaveRequestRepository.save(any(LeaveRequest.class))).thenAnswer(inv -> {
            LeaveRequest lr = inv.getArgument(0);
            lr.setId(100L);
            return lr;
        });

        LeaveRequest valid = new LeaveRequest();
        valid.setEmployeeId(1L);
        valid.setLeaveType("casual");
        valid.setStartDate(LocalDate.of(2026, 12, 18));
        valid.setEndDate(LocalDate.of(2026, 12, 19));

        ResponseEntity<?> created = controller.applyForLeave(valid, empAuth);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertEquals(1.0, ((LeaveRequest) created.getBody()).getTotalDays());
        verify(auditTrailService).recordMutation(eq("LEAVE_APPLIED"), eq("LeaveRequest"), eq(100L), isNull(), any(), anyString());
    }

    @Test
    void managerTeamApprovals_andS3Presign() throws Exception {
        stubRole("mgr@hrms.test", "MANAGER");
        stubRole("hr@hrms.test", "HR_ADMIN");
        Employee mgr = employee(10L, "mgr@hrms.test", "M010", 1L, null);
        Employee directReport = employee(11L, "dr@hrms.test", "E011", 1L, "mgr@hrms.test");
        Employee outsider = employee(12L, "out@hrms.test", "E012", 1L, "other@hrms.test");

        when(employeeRepository.findFirstByEmailIgnoreCase("mgr@hrms.test")).thenReturn(Optional.of(mgr));
        when(employeeRepository.findAll()).thenReturn(List.of(mgr, directReport, outsider));

        LeaveRequest drLeave = new LeaveRequest();
        drLeave.setId(21L);
        drLeave.setEmployeeId(11L);
        drLeave.setLeaveType("UNPAID");
        drLeave.setStartDate(LocalDate.of(2026, 12, 22));
        drLeave.setEndDate(LocalDate.of(2026, 12, 22));
        drLeave.setTotalDays(1.0);
        drLeave.setStatus("PENDING");
        drLeave.setAttachmentUrl("https://bucket.s3.amazonaws.com/leaves/doc.pdf");

        when(leaveRequestRepository.findByStatusOrderByCreatedAtDesc("PENDING")).thenReturn(List.of(drLeave));
        when(employeeRepository.findAllById(any())).thenReturn(List.of(directReport));
        when(employeeRepository.findById(11L)).thenReturn(Optional.of(directReport));
        when(userRepository.findByEmailIgnoreCase("dr@hrms.test")).thenReturn(Optional.empty());

        ResponseEntity<List<LeaveRequest>> mgrPending = controller.getPendingApprovals(mgrAuth);
        assertEquals(1, mgrPending.getBody().size());

        when(leaveRequestRepository.findById(21L)).thenReturn(Optional.of(drLeave));
        when(leaveRequestRepository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        ResponseEntity<?> approved = controller.approveLeave(21L, null, mgrAuth);
        assertEquals(HttpStatus.OK, approved.getStatusCode());

        LeaveWorkflowController s3Controller = new LeaveWorkflowController(
                leaveRequestRepository, leaveBalanceRepository, leavePolicyRepository,
                auditTrailService, userRepository, employeeRepository, holidayRepository,
                emailService, s3Presigner, "my-bucket", "s3"
        );
        when(presignedGetObjectRequest.url()).thenReturn(new URL("https://presigned.example.com/leaves/doc.pdf"));
        when(s3Presigner.presignGetObject(any(GetObjectPresignRequest.class))).thenReturn(presignedGetObjectRequest);

        ResponseEntity<?> s3Resp = s3Controller.getLeaveAttachment(21L, hrAuth);
        assertEquals(HttpStatus.OK, s3Resp.getStatusCode());
        assertEquals("https://presigned.example.com/leaves/doc.pdf", ((Map<?, ?>) s3Resp.getBody()).get("url"));
        verify(s3Presigner).presignGetObject(any(GetObjectPresignRequest.class));
    }
}