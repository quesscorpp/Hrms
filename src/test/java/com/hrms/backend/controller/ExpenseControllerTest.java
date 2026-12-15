package com.hrms.backend.controller;

import com.hrms.backend.entity.ExpenseClaim;
import com.hrms.backend.service.ExpenseService;
import com.hrms.backend.service.S3Service;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExpenseControllerTest {

    @Mock
    private ExpenseService expenseService;

    private ExpenseController controller;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        controller = new ExpenseController(expenseService);
        auth = new UsernamePasswordAuthenticationToken("user@hrms.test", "pw", List.of());
    }

    @Test
    void submitListGetApproveRejectAndPayFlows() {
        ExpenseClaim input = new ExpenseClaim();
        input.setTitle("Travel");
        input.setAmount(new BigDecimal("500.00"));

        ExpenseClaim saved = new ExpenseClaim();
        saved.setId(10L);
        saved.setStatus("PENDING");

        when(expenseService.submitClaim(any(ExpenseClaim.class), eq("user@hrms.test"))).thenReturn(saved);
        ResponseEntity<?> created = controller.submitClaim(input, auth);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());

        when(expenseService.listClaims("PENDING", null)).thenReturn(List.of(saved));
        assertEquals(HttpStatus.OK, controller.listClaims("PENDING", null).getStatusCode());

        when(expenseService.getClaim(10L)).thenReturn(saved);
        assertEquals(HttpStatus.OK, controller.getClaim(10L).getStatusCode());

        when(expenseService.approveClaim(10L, "Ok", "user@hrms.test")).thenReturn(saved);
        assertEquals(HttpStatus.OK,
                controller.approveClaim(10L, Map.of("comment", "Ok"), auth).getStatusCode());

        when(expenseService.managerApprove(10L, "user@hrms.test")).thenReturn(saved);
        assertEquals(HttpStatus.OK, controller.managerApprove(10L, auth).getStatusCode());

        when(expenseService.financeApprove(10L, "user@hrms.test")).thenReturn(saved);
        assertEquals(HttpStatus.OK, controller.financeApprove(10L, auth).getStatusCode());

        when(expenseService.markPaid(10L, "REF-1", "user@hrms.test")).thenReturn(saved);
        assertEquals(HttpStatus.OK,
                controller.markPaid(10L, Map.of("paymentReference", "REF-1"), auth).getStatusCode());

        when(expenseService.rejectClaim(10L, "Invalid bill", "user@hrms.test")).thenReturn(saved);
        assertEquals(HttpStatus.OK,
                controller.rejectClaim(10L, Map.of("reason", "Invalid bill"), auth).getStatusCode());
        assertEquals(HttpStatus.OK,
                controller.rejectClaimPost(10L, Map.of("comment", "Invalid bill"), auth).getStatusCode());
    }

    @Test
    void receiptUploadDownloadAndPresignedUrlFlows() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "bill.pdf", "application/pdf", "pdf-bytes".getBytes());
        ExpenseClaim claim = new ExpenseClaim();
        claim.setId(10L);

        when(expenseService.uploadReceipt(10L, file, "user@hrms.test")).thenReturn(claim);
        assertEquals(HttpStatus.OK, controller.uploadReceipt(10L, file, auth).getStatusCode());

        when(expenseService.getReceiptPresignedUrl(10L)).thenReturn("https://example.com/bill.pdf");
        ResponseEntity<?> urlRes = controller.getReceiptUrl(10L);
        assertEquals(HttpStatus.OK, urlRes.getStatusCode());
        assertEquals("https://example.com/bill.pdf", ((Map<?, ?>) urlRes.getBody()).get("url"));

        S3Service.DownloadedFile downloaded = mock(S3Service.DownloadedFile.class);
        when(downloaded.contentType()).thenReturn("application/pdf");
        when(downloaded.fileName()).thenReturn("bill.pdf");
        when(downloaded.bytes()).thenReturn("pdf-bytes".getBytes());
        when(expenseService.downloadReceipt(10L)).thenReturn(downloaded);

        ResponseEntity<byte[]> dlRes = controller.downloadReceipt(10L);
        assertEquals(HttpStatus.OK, dlRes.getStatusCode());
        assertEquals(MediaType.APPLICATION_PDF, dlRes.getHeaders().getContentType());
        assertEquals("pdf-bytes", new String(dlRes.getBody()));
    }
}