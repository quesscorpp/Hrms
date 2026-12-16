package com.hrms.backend.controller;

import com.hrms.backend.entity.Document;
import com.hrms.backend.repository.DocumentRepository;
import com.hrms.backend.service.DocumentUploadService;
import com.hrms.backend.service.DocumentUploadedEvent;
import com.hrms.backend.service.S3Service;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DocumentControllerTest {

    @Mock private DocumentRepository documentRepository;
    @Mock private S3Service s3Service;
    @Mock private DocumentUploadService documentUploadService;
    @Mock private ApplicationEventPublisher eventPublisher;

    private DocumentController controller;

    @BeforeEach
    void setUp() {
        controller = new DocumentController(
                documentRepository, s3Service, documentUploadService, eventPublisher);
        ReflectionTestUtils.setField(controller, "storageType", "local");
    }

    @Test
    void uploadListDownloadAndReviewDocumentFlows() throws Exception {
        MockMultipartFile empty = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[0]);
        assertThrows(IllegalArgumentException.class,
                () -> controller.uploadDocument(empty, "EMPLOYEE", "Varma", "v@hrms.test", "PAN"));

        MockMultipartFile valid = new MockMultipartFile("file", "pan.pdf", "application/pdf", "data".getBytes());
        when(s3Service.uploadFile(valid, "documents/")).thenReturn("/uploads/documents/pan.pdf");
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            if (d.getId() == null) d.setId(15L);
            return d;
        });

        ResponseEntity<Document> uploaded = controller.uploadDocument(
                valid, "EMPLOYEE", "Varma", "v@hrms.test", "PAN");
        assertEquals(HttpStatus.OK, uploaded.getStatusCode());
        assertEquals("MALWARE_SCANNING", uploaded.getBody().getStatus());
        assertEquals("SCANNING", uploaded.getBody().getScanStatus());
        verify(eventPublisher).publishEvent(any(DocumentUploadedEvent.class));

        when(documentRepository.findAll()).thenReturn(List.of(uploaded.getBody()));
        assertEquals(1, controller.getAllDocuments().getBody().size());

        Document doc = uploaded.getBody();
        when(documentRepository.findById(15L)).thenReturn(Optional.of(doc));

        // Cannot verify while scan is in progress
        assertThrows(IllegalArgumentException.class, () -> controller.verifyDocument(15L));

        when(s3Service.generatePresignedUrl("/uploads/documents/pan.pdf")).thenReturn("https://signed/pan.pdf");
        ResponseEntity<?> urlRes = controller.getDocumentFileUrl(15L);
        assertEquals(HttpStatus.OK, urlRes.getStatusCode());
        assertEquals("https://signed/pan.pdf", ((Map<?, ?>) urlRes.getBody()).get("url"));

        // Quarantined doc blocks download (423) and HR verification
        doc.setStatus("QUARANTINED");
        doc.setScanStatus("INFECTED");
        assertEquals(423, controller.getDocumentFileUrl(15L).getStatusCode().value());
        assertThrows(IllegalArgumentException.class, () -> controller.verifyDocument(15L));

        // Clean scan moves document to PENDING -> HR can verify, reject, or request reupload
        doc.setStatus("PENDING");
        doc.setScanStatus("CLEAN");

        ResponseEntity<Document> verified = controller.verifyDocument(15L);
        assertEquals("VERIFIED", verified.getBody().getStatus());
        assertNotNull(verified.getBody().getReviewedOn());

        ResponseEntity<Document> rejected = controller.rejectDocument(15L, Map.of("reason", "Blurry"));
        assertEquals("REJECTED", rejected.getBody().getStatus());
        assertEquals("Blurry", rejected.getBody().getRemarks());

        ResponseEntity<Document> reupload = controller.requestReupload(15L, Map.of("note", "Upload clear copy"));
        assertEquals("REUPLOAD_REQUESTED", reupload.getBody().getStatus());
        assertEquals("Upload clear copy", reupload.getBody().getRemarks());
    }
}