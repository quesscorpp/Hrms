package com.hrms.backend.service;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.ExpenseClaim;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.ExpenseClaimRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    @Mock private ExpenseClaimRepository expenseClaimRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private S3Service s3Service;
    @Mock private AuditLogRepository auditLogRepository;

    private ExpenseService service;

    @BeforeEach
    void setUp() {
        service = new ExpenseService(
                expenseClaimRepository, employeeRepository, s3Service, auditLogRepository);
    }

    private Employee sampleEmployee(Long id, String name, Long orgId) {
        Employee emp = new Employee();
        emp.setId(id);
        emp.setFirstName(name);
        emp.setLastName("User");
        if (orgId != null) {
            Organization org = new Organization();
            org.setId(orgId);
            emp.setOrganization(org);
        }
        return emp;
    }

    @Test
    void submitClaim_successAndValidationErrors() {
        ExpenseClaim bad = new ExpenseClaim();
        assertThrows(ResponseStatusException.class, () -> service.submitClaim(bad, "actor@hrms.test"));

        ExpenseClaim noTitle = new ExpenseClaim();
        noTitle.setEmployeeId(1L);
        noTitle.setCategory("TRAVEL");
        noTitle.setAmount(BigDecimal.TEN);
        assertThrows(ResponseStatusException.class, () -> service.submitClaim(noTitle, "actor@hrms.test"));

        ExpenseClaim noCategory = new ExpenseClaim();
        noCategory.setEmployeeId(1L);
        noCategory.setTitle("Lunch");
        noCategory.setAmount(BigDecimal.TEN);
        assertThrows(ResponseStatusException.class, () -> service.submitClaim(noCategory, "actor@hrms.test"));

        ExpenseClaim zeroAmount = new ExpenseClaim();
        zeroAmount.setEmployeeId(1L);
        zeroAmount.setTitle("Lunch");
        zeroAmount.setCategory("FOOD");
        zeroAmount.setAmount(BigDecimal.ZERO);
        assertThrows(ResponseStatusException.class, () -> service.submitClaim(zeroAmount, "actor@hrms.test"));

        ExpenseClaim valid = new ExpenseClaim();
        valid.setEmployeeId(1L);
        valid.setTitle("  Cab Fare ");
        valid.setCategory("travel");
        valid.setAmount(new BigDecimal("250.5"));

        when(employeeRepository.findById(1L)).thenReturn(Optional.of(sampleEmployee(1L, "Varma", 3L)));
        when(expenseClaimRepository.save(any(ExpenseClaim.class))).thenAnswer(inv -> {
            ExpenseClaim c = inv.getArgument(0);
            c.setId(77L);
            return c;
        });

        ExpenseClaim saved = service.submitClaim(valid, "varma@hrms.test");
        assertEquals(77L, saved.getId());
        assertEquals("Cab Fare", saved.getTitle());
        assertEquals("TRAVEL", saved.getCategory());
        assertEquals(new BigDecimal("250.50"), saved.getAmount());
        assertEquals("INR", saved.getCurrency());
        assertEquals("PENDING", saved.getStatus());
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    void uploadReceipt_andPresignedDownloadFlows() throws IOException {
        ExpenseClaim claim = new ExpenseClaim();
        claim.setId(12L);
        claim.setEmployeeId(1L);
        claim.setStatus("PENDING");

        when(expenseClaimRepository.findById(12L)).thenReturn(Optional.of(claim));
        when(employeeRepository.findById(1L)).thenReturn(Optional.of(sampleEmployee(1L, "Varma", null)));

        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
        assertThrows(ResponseStatusException.class, () -> service.uploadReceipt(12L, emptyFile, "hr@hrms.test"));

        MockMultipartFile badType = new MockMultipartFile("file", "script.exe", "application/octet-stream", "abc".getBytes());
        assertThrows(ResponseStatusException.class, () -> service.uploadReceipt(12L, badType, "hr@hrms.test"));

        MockMultipartFile validPdf = new MockMultipartFile("file", "bill.pdf", "application/pdf", "%PDF-1.4".getBytes());
        when(s3Service.uploadFile(validPdf, "receipts")).thenReturn("https://bucket/receipts/bill.pdf");
        when(expenseClaimRepository.save(any(ExpenseClaim.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpenseClaim uploaded = service.uploadReceipt(12L, validPdf, "hr@hrms.test");
        assertEquals("https://bucket/receipts/bill.pdf", uploaded.getReceiptUrl());

        when(s3Service.generatePresignedUrl("https://bucket/receipts/bill.pdf")).thenReturn("https://signed-url");
        assertEquals("https://signed-url", service.getReceiptPresignedUrl(12L));

        S3Service.DownloadedFile downloaded = mock(S3Service.DownloadedFile.class);
        when(s3Service.downloadFile("https://bucket/receipts/bill.pdf")).thenReturn(downloaded);
        assertSame(downloaded, service.downloadReceipt(12L));
    }

    @Test
    void approveClaimUnified_andStateMachine_andListing() {
        ExpenseClaim claim = new ExpenseClaim();
        claim.setId(30L);
        claim.setEmployeeId(2L);
        claim.setStatus("PENDING");

        when(expenseClaimRepository.findById(30L)).thenReturn(Optional.of(claim));
        when(employeeRepository.findById(2L)).thenReturn(Optional.of(sampleEmployee(2L, "Ravi", null)));
        when(expenseClaimRepository.save(any(ExpenseClaim.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpenseClaim step1 = service.approveClaim(30L, "Looks valid", "mgr@hrms.test");
        assertEquals("MANAGER_APPROVED", step1.getStatus());

        ExpenseClaim step2 = service.approveClaim(30L, null, "fin@hrms.test");
        assertEquals("FINANCE_APPROVED", step2.getStatus());

        assertThrows(ResponseStatusException.class, () -> service.approveClaim(30L, "Again", "fin@hrms.test"));

        ExpenseClaim paid = service.markPaid(30L, null, "fin@hrms.test");
        assertEquals("PAID", paid.getStatus());
        assertEquals("PAY-30", paid.getPaymentReference());

        ResponseStatusException rejectPaidEx = assertThrows(ResponseStatusException.class,
                () -> service.rejectClaim(30L, "Too late", "mgr@hrms.test"));
        assertEquals(HttpStatus.CONFLICT, rejectPaidEx.getStatusCode());

        ExpenseClaim pendingClaim = new ExpenseClaim();
        pendingClaim.setId(31L);
        pendingClaim.setEmployeeId(2L);
        pendingClaim.setStatus("PENDING");
        when(expenseClaimRepository.findById(31L)).thenReturn(Optional.of(pendingClaim));

        assertThrows(ResponseStatusException.class, () -> service.rejectClaim(31L, " ", "mgr@hrms.test"));
        ExpenseClaim rejected = service.rejectClaim(31L, "Missing GST bill", "mgr@hrms.test");
        assertEquals("REJECTED", rejected.getStatus());

        when(expenseClaimRepository.findByEmployeeIdOrderByCreatedAtDesc(2L)).thenReturn(List.of(paid, rejected));
        when(expenseClaimRepository.findByStatusIgnoreCaseOrderByCreatedAtDesc("PAID")).thenReturn(List.of(paid));
        when(expenseClaimRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(paid, rejected));
        when(employeeRepository.findAllById(any())).thenReturn(List.of(sampleEmployee(2L, "Ravi", null)));

        assertEquals(1, service.listClaims("PAID", 2L).size());
        assertEquals(1, service.listClaims("PAID", null).size());
        assertEquals(2, service.listClaims(null, null).size());
    }
}