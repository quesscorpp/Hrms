package com.hrms.backend.controller;

import com.hrms.backend.entity.Document;
import com.hrms.backend.repository.DocumentRepository;
import com.hrms.backend.service.DocumentUploadService;
import com.hrms.backend.service.DocumentUploadedEvent;
import com.hrms.backend.service.S3Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    private final DocumentRepository documentRepository;
    private final S3Service s3Service;
    private final DocumentUploadService documentUploadService;
    private final ApplicationEventPublisher eventPublisher;

    @Value("${app.storage.type:local}")
    private String storageType;

    public DocumentController(DocumentRepository documentRepository,
                              S3Service s3Service,
                              DocumentUploadService documentUploadService,
                              ApplicationEventPublisher eventPublisher) {
        this.documentRepository = documentRepository;
        this.s3Service = s3Service;
        this.documentUploadService = documentUploadService;
        this.eventPublisher = eventPublisher;
    }

    @GetMapping
    public ResponseEntity<List<Document>> getAllDocuments() {
        return ResponseEntity.ok(documentRepository.findAll());
    }

    @PostMapping
    public ResponseEntity<Document> uploadDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam("ownerType") String ownerType,
            @RequestParam("ownerName") String ownerName,
            @RequestParam("email") String email,
            @RequestParam("docType") String docType) throws IOException {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Document file is required");
        }
        documentUploadService.validateDocumentMetadata(
                file.getOriginalFilename(), file.getContentType(), file.getSize());

        String fileUrl = s3Service.uploadFile(file, "documents/");

        Document doc = new Document();
        doc.setOwnerType(ownerType);
        doc.setOwnerName(ownerName);
        doc.setEmail(email);
        doc.setDocType(docType);
        doc.setFileName(file.getOriginalFilename());
        doc.setFileType(file.getContentType());
        doc.setFileUrl(fileUrl);
        doc.setStatus("MALWARE_SCANNING");
        doc.setScanStatus("SCANNING");

        Document saved = documentRepository.save(doc);

        eventPublisher.publishEvent(new DocumentUploadedEvent(
                saved.getId(),
                saved.getFileUrl(),
                saved.getFileName(),
                saved.getFileType(),
                saved.getOwnerType(),
                saved.getOwnerName(),
                saved.getEmail(),
                storageType
        ));

        return ResponseEntity.ok(saved);
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<?> getDocumentFileUrl(@PathVariable Long id) {
        Document doc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));

        if ("QUARANTINED".equalsIgnoreCase(doc.getStatus())) {
            return ResponseEntity.status(423).body(Map.of(
                    "error", "Document is quarantined due to malware scan and cannot be downloaded.",
                    "status", doc.getStatus()
            ));
        }

        String presignedUrl = s3Service.generatePresignedUrl(doc.getFileUrl());
        return ResponseEntity.ok(Map.of("url", presignedUrl));
    }

    @PutMapping("/{id}/verify")
    public ResponseEntity<Document> verifyDocument(@PathVariable Long id) {
        Document doc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));
        if ("MALWARE_SCANNING".equalsIgnoreCase(doc.getStatus())
                || "SCANNING".equalsIgnoreCase(doc.getScanStatus())) {
            throw new IllegalArgumentException("Document is still being scanned for malware and cannot be verified yet");
        }
        if ("QUARANTINED".equalsIgnoreCase(doc.getStatus())
                || "INFECTED".equalsIgnoreCase(doc.getScanStatus())) {
            throw new IllegalArgumentException("Quarantined document cannot be verified");
        }
        doc.setStatus("VERIFIED");
        doc.setRemarks(null);
        doc.setReviewedOn(LocalDateTime.now());
        return ResponseEntity.ok(documentRepository.save(doc));
    }

    @PutMapping("/{id}/reject")
    public ResponseEntity<Document> rejectDocument(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Document doc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));
        doc.setStatus("REJECTED");
        doc.setRemarks(body.get("reason"));
        doc.setReviewedOn(LocalDateTime.now());
        return ResponseEntity.ok(documentRepository.save(doc));
    }

    @PutMapping("/{id}/request-reupload")
    public ResponseEntity<Document> requestReupload(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Document doc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));
        doc.setStatus("REUPLOAD_REQUESTED");
        doc.setRemarks(body.get("note"));
        doc.setReviewedOn(LocalDateTime.now());
        return ResponseEntity.ok(documentRepository.save(doc));
    }
}