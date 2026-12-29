package com.hrms.backend.controller;

import com.hrms.backend.entity.Document;
import com.hrms.backend.repository.DocumentRepository;
import com.hrms.backend.service.DocumentUploadService;
import com.hrms.backend.service.DocumentUploadedEvent;
import com.hrms.backend.service.S3Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
        if (docType == null || docType.isBlank()) {
            throw new IllegalArgumentException("Document type is required");
        }
        documentUploadService.validateDocumentMetadata(
                file.getOriginalFilename(), file.getContentType(), file.getSize());
        documentUploadService.validateDocumentContent(file);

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

        if ("QUARANTINED".equalsIgnoreCase(doc.getStatus())
                || "INFECTED".equalsIgnoreCase(doc.getScanStatus())) {
            return ResponseEntity.status(423).body(Map.of(
                    "error", "Document is quarantined due to malware scan and cannot be downloaded.",
                    "status", doc.getStatus()
            ));
        }

        String presignedUrl = s3Service.generatePresignedUrl(doc.getFileUrl());
        return ResponseEntity.ok(Map.of("url", presignedUrl));
    }

    @GetMapping("/{id}/download")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> downloadDocument(@PathVariable Long id) {
        Document doc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));

        if ("QUARANTINED".equalsIgnoreCase(doc.getStatus())
                || "INFECTED".equalsIgnoreCase(doc.getScanStatus())) {
            return ResponseEntity.status(423).body(Map.of(
                    "error", "Document is quarantined due to malware scan and cannot be downloaded.",
                    "status", doc.getStatus()
            ));
        }

        try {
            S3Service.DownloadedFile downloaded = s3Service.downloadFile(doc.getFileUrl());
            MediaType mediaType;
            try {
                String ct = (downloaded.contentType() != null && !downloaded.contentType().isBlank())
                        ? downloaded.contentType()
                        : doc.getFileType();
                mediaType = (ct != null && !ct.isBlank())
                        ? MediaType.parseMediaType(ct)
                        : MediaType.APPLICATION_OCTET_STREAM;
            } catch (Exception ex) {
                mediaType = MediaType.APPLICATION_OCTET_STREAM;
            }

            String rawName = (doc.getFileName() != null && !doc.getFileName().isBlank())
                    ? doc.getFileName()
                    : downloaded.fileName();
            String safeName = rawName != null ? rawName.replaceAll("[^a-zA-Z0-9._-]", "_") : "document";

            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + safeName + "\"")
                    .body(downloaded.bytes());
        } catch (IOException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                    "error", "Document file could not be retrieved: " + ex.getMessage()
            ));
        }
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
    public ResponseEntity<Document> rejectDocument(@PathVariable Long id,
                                                   @RequestBody(required = false) Map<String, String> body) {
        Document doc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));
        String reason = null;
        if (body != null) {
            reason = body.get("reason");
            if (reason == null || reason.isBlank()) {
                reason = body.get("rejectionReason");
            }
        }
        doc.setStatus("REJECTED");
        doc.setRemarks(reason);
        doc.setReviewedOn(LocalDateTime.now());
        return ResponseEntity.ok(documentRepository.save(doc));
    }

    @PutMapping("/{id}/request-reupload")
    public ResponseEntity<Document> requestReupload(@PathVariable Long id,
                                                    @RequestBody(required = false) Map<String, String> body) {
        Document doc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));
        doc.setStatus("REUPLOAD_REQUESTED");
        doc.setRemarks(body != null ? body.get("note") : null);
        doc.setReviewedOn(LocalDateTime.now());
        return ResponseEntity.ok(documentRepository.save(doc));
    }
}