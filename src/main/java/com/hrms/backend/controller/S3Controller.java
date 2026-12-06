package com.hrms.backend.controller;

import com.hrms.backend.service.DocumentUploadService;
import com.hrms.backend.service.S3Service;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

@RestController
@RequestMapping("/api/v1/s3")
public class S3Controller {

    private final S3Presigner s3Presigner;
    private final S3Service s3Service;
    private final DocumentUploadService documentUploadService;
    private final String bucketName;

    public S3Controller(
            S3Presigner s3Presigner,
            S3Service s3Service,
            DocumentUploadService documentUploadService,
            @Value("${aws.s3.bucket-name:local-test-bucket}") String bucketName) {
        this.s3Presigner = s3Presigner;
        this.s3Service = s3Service;
        this.documentUploadService = documentUploadService;
        this.bucketName = bucketName;
    }

    @PostMapping("/upload-logo")
    public ResponseEntity<?> uploadLogo(@RequestParam("file") MultipartFile file) throws IOException {
        Map<String, String> response = new HashMap<>();
        if (file == null || file.isEmpty()) {
            response.put("message", "Logo file is required");
            return ResponseEntity.badRequest().body(response);
        }

        String fileUrl = s3Service.uploadLogo(file);
        response.put("url", fileUrl);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/documents/presigned-url")
    public ResponseEntity<?> generateDocumentPresignedUrl(@RequestBody DocumentPresignRequest request) {
        try {
            Map<String, Object> result = documentUploadService.generateDocumentPresignedUrl(
                    request.getFileName(),
                    request.getContentType(),
                    request.getFileSizeBytes(),
                    request.getEmployeeId()
            );
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/documents/local-upload")
    public ResponseEntity<?> uploadLocalDocument(
            @RequestParam("key") String key,
            @RequestParam("file") MultipartFile file) throws IOException {
        try {
            String url = documentUploadService.saveLocalDocument(key, file);
            return ResponseEntity.ok(Map.of("url", url, "objectKey", key));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/presigned-url")
    public ResponseEntity<?> generatePresignedUrl(
            @RequestParam String fileName,
            @RequestParam String contentType) {

        String uniqueFileName = "company-logos/" + UUID.randomUUID() + "-" + fileName;

        PutObjectRequest objectRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(uniqueFileName)
                .contentType(contentType)
                .build();

        PresignedPutObjectRequest presignedRequest = s3Presigner.presignPutObject(r -> r
                .signatureDuration(Duration.ofMinutes(10))
                .putObjectRequest(objectRequest)
        );

        String uploadUrl = presignedRequest.url().toString();
        String fileUrl = uploadUrl.substring(0, uploadUrl.indexOf("?"));

        Map<String, String> response = new HashMap<>();
        response.put("uploadUrl", uploadUrl);
        response.put("fileUrl", fileUrl);

        return ResponseEntity.ok(response);
    }

    public static class DocumentPresignRequest {
        private String fileName;
        private String contentType;
        private Long fileSizeBytes;
        private Long employeeId;

        public String getFileName() { return fileName; }
        public void setFileName(String fileName) { this.fileName = fileName; }
        public String getContentType() { return contentType; }
        public void setContentType(String contentType) { this.contentType = contentType; }
        public Long getFileSizeBytes() { return fileSizeBytes; }
        public void setFileSizeBytes(Long fileSizeBytes) { this.fileSizeBytes = fileSizeBytes; }
        public Long getEmployeeId() { return employeeId; }
        public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
    }
}