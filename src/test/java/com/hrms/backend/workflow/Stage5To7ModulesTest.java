package com.hrms.backend.workflow;

import com.hrms.backend.entity.*;
import com.hrms.backend.repository.*;
import com.hrms.backend.service.AssetService;
import com.hrms.backend.service.ExpenseService;
import com.hrms.backend.service.OffboardingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:stage5-7-workflow-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.storage.type=local"
})
class Stage5To7ModulesTest {

    @Autowired private AssetService assetService;
    @Autowired private ExpenseService expenseService;
    @Autowired private OffboardingService offboardingService;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private EmployeeRepository employeeRepository;
    @Autowired private AssetRepository assetRepository;

    private Employee createActiveEmployee(String code, String email) {
        Organization org = organizationRepository.findAll().stream().findFirst().orElseGet(() -> {
            Organization o = new Organization();
            o.setName("Quess Corp");
            return organizationRepository.saveAndFlush(o);
        });
        Employee emp = new Employee();
        emp.setOrganization(org);
        emp.setEmployeeCode(code);
        emp.setFirstName("Test");
        emp.setLastName(code);
        emp.setEmail(email);
        emp.setState("Telangana");
        emp.setStatus("ACTIVE");
        return employeeRepository.saveAndFlush(emp);
    }

    @Test
    void taskN51_assetLifecycle_blocksDeleteWhileAssignedToActiveEmployee_andTracksHistory() {
        Employee emp = createActiveEmployee("AST001", "ast001@hrms.test");

        Asset req = new Asset();
        req.setAssetTag("LAP-2026-001");
        req.setName("MacBook Pro 14");
        req.setCategory("LAPTOP");
        req.setConditionStatus("NEW");
        Asset created = assetService.createAsset(req, "it@hrms.test");
        assertEquals("AVAILABLE", created.getStatus());

        Asset assigned = assetService.assignAsset(created.getId(), emp.getId(), "NEW", "Handed over with charger", "it@hrms.test");
        assertEquals("ASSIGNED", assigned.getStatus());
        assertEquals(emp.getId(), assigned.getAssignedEmployeeId());

        ResponseStatusException deleteBlocked = assertThrows(
                ResponseStatusException.class,
                () -> assetService.deleteAsset(created.getId(), "hr@hrms.test"));
        assertEquals(HttpStatus.CONFLICT, deleteBlocked.getStatusCode());

        Asset returned = assetService.returnAsset(created.getId(), "GOOD", "Returned cleanly", "it@hrms.test");
        assertEquals("AVAILABLE", returned.getStatus());
        assertNull(returned.getAssignedEmployeeId());

        List<AssetHistory> history = assetService.getAssetHistory(created.getId());
        assertTrue(history.size() >= 3);

        assetService.deleteAsset(created.getId(), "hr@hrms.test");
        assertFalse(assetRepository.existsById(created.getId()));
    }

    @Test
    void taskN52_expenseWorkflow_enforcesStateMachine_receiptUpload_andMandatoryRejectionReason() {
        Employee emp = createActiveEmployee("EXP001", "exp001@hrms.test");

        ExpenseClaim req = new ExpenseClaim();
        req.setEmployeeId(emp.getId());
        req.setTitle("Client Travel Reimbursement");
        req.setCategory("TRAVEL");
        req.setAmount(new BigDecimal("4250.50"));
        req.setExpenseDate(LocalDate.of(2026, 12, 10));
        ExpenseClaim claim = expenseService.submitClaim(req, "emp@hrms.test");
        assertEquals("PENDING", claim.getStatus());

        MockMultipartFile receipt = new MockMultipartFile(
                "file", "flight-receipt.pdf", "application/pdf", "%PDF-1.4 test receipt".getBytes());
        ExpenseClaim withReceipt = expenseService.uploadReceipt(claim.getId(), receipt, "emp@hrms.test");
        assertNotNull(withReceipt.getReceiptUrl());

        ResponseStatusException skipError = assertThrows(
                ResponseStatusException.class,
                () -> expenseService.financeApprove(claim.getId(), "finance@hrms.test"));
        assertEquals(HttpStatus.CONFLICT, skipError.getStatusCode());

        ExpenseClaim mgrApproved = expenseService.managerApprove(claim.getId(), "mgr@hrms.test");
        assertEquals("MANAGER_APPROVED", mgrApproved.getStatus());

        ExpenseClaim finApproved = expenseService.financeApprove(claim.getId(), "finance@hrms.test");
        assertEquals("FINANCE_APPROVED", finApproved.getStatus());

        ExpenseClaim paid = expenseService.markPaid(claim.getId(), "UTR-99887766", "finance@hrms.test");
        assertEquals("PAID", paid.getStatus());
        assertEquals("UTR-99887766", paid.getPaymentReference());

        ExpenseClaim req2 = new ExpenseClaim();
        req2.setEmployeeId(emp.getId());
        req2.setTitle("Unapproved Gadget");
        req2.setCategory("EQUIPMENT");
        req2.setAmount(new BigDecimal("1999.00"));
        ExpenseClaim claim2 = expenseService.submitClaim(req2, "emp@hrms.test");

        ResponseStatusException missingReason = assertThrows(
                ResponseStatusException.class,
                () -> expenseService.rejectClaim(claim2.getId(), "   ", "mgr@hrms.test"));
        assertEquals(HttpStatus.BAD_REQUEST, missingReason.getStatusCode());

        ExpenseClaim rejected = expenseService.rejectClaim(claim2.getId(), "Missing prior approval", "mgr@hrms.test");
        assertEquals("REJECTED", rejected.getStatus());
        assertEquals("Missing prior approval", rejected.getRejectionReason());
    }

    @Test
    void taskN53_offboardingWorkflow_locksHandoverNotesReadOnly_andBlocksFnfUntilClearancesAndAssetsReturned() {
        Employee emp = createActiveEmployee("OFF001", "off001@hrms.test");

        Asset laptopReq = new Asset();
        laptopReq.setAssetTag("LAP-OFF-001");
        laptopReq.setName("ThinkPad X1");
        laptopReq.setCategory("LAPTOP");
        Asset laptop = assetService.createAsset(laptopReq, "it@hrms.test");
        assetService.assignAsset(laptop.getId(), emp.getId(), "GOOD", "Issued at onboarding", "it@hrms.test");

        OffboardingRequest initReq = new OffboardingRequest();
        initReq.setEmployeeId(emp.getId());
        initReq.setResignationDate(LocalDate.of(2026, 12, 1));
        initReq.setLastWorkingDay(LocalDate.of(2026, 12, 31));
        initReq.setReason("Career transition");
        OffboardingRequest offboarding = offboardingService.initiate(initReq, "hr@hrms.test");
        assertEquals("INITIATED", offboarding.getStatus());

        OffboardingRequest withNotes = offboardingService.submitHandoverNotes(
                offboarding.getId(), "Handed over repos, KT docs, and runbooks to team.", "off001@hrms.test");
        assertNotNull(withNotes.getHandoverSubmittedAt());

        ResponseStatusException readOnlyBlocked = assertThrows(
                ResponseStatusException.class,
                () -> offboardingService.submitHandoverNotes(offboarding.getId(), "Trying to overwrite notes", "off001@hrms.test"));
        assertEquals(HttpStatus.CONFLICT, readOnlyBlocked.getStatusCode());

        ResponseStatusException fnfBlocked1 = assertThrows(
                ResponseStatusException.class,
                () -> offboardingService.settleFnf(offboarding.getId(), new BigDecimal("55000.00"), "finance@hrms.test"));
        assertEquals(HttpStatus.CONFLICT, fnfBlocked1.getStatusCode());
        assertTrue(fnfBlocked1.getReason().contains("IT clearance"));
        assertTrue(fnfBlocked1.getReason().contains("Finance clearance"));
        assertTrue(fnfBlocked1.getReason().contains("unreturned asset"));

        offboardingService.clearIt(offboarding.getId(), "Email disabled", "it@hrms.test");
        offboardingService.clearFinance(offboarding.getId(), "No pending advances", "finance@hrms.test");

        Map<String, Object> midSummary = offboardingService.getChecklistSummary(offboarding.getId());
        assertEquals(false, midSummary.get("fnfReady"));

        ResponseStatusException fnfBlockedByAsset = assertThrows(
                ResponseStatusException.class,
                () -> offboardingService.settleFnf(offboarding.getId(), new BigDecimal("55000.00"), "finance@hrms.test"));
        assertEquals(HttpStatus.CONFLICT, fnfBlockedByAsset.getStatusCode());
        assertTrue(fnfBlockedByAsset.getReason().contains("unreturned asset"));

        assetService.returnAsset(laptop.getId(), "GOOD", "Returned during exit", "it@hrms.test");
        OffboardingRequest settled = offboardingService.settleFnf(
                offboarding.getId(), new BigDecimal("55000.00"), "finance@hrms.test");
        assertEquals("COMPLETED", settled.getStatus());
        assertTrue(settled.getFnfSettled());
        assertEquals(new BigDecimal("55000.00"), settled.getFnfAmount());

        Employee exited = employeeRepository.findById(emp.getId()).orElseThrow();
        assertEquals("EXITED", exited.getStatus());
    }
}