package com.hrms.backend.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

@Service
public class DocumentUploadService {

    public static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5 MB
    private static final int PRESIGNED_EXPIRY_MINUTES = 10;

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/jpg"
    );

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".pdf", ".jpg", ".jpeg");

    private final S3Presigner s3Presigner;
    private final String storageType;
    private final String localUploadDir;
    private final String baseUrl;
    private final String bucketName;

    public DocumentUploadService(
            S3Presigner s3Presigner,
            @Value("${app.storage.type:local}") String storageType,
            @Value("${app.storage.local-dir:./uploads}") String localUploadDir,
            @Value("${app.base-url:http://localhost:8080}") String baseUrl,
            @Value("${aws.s3.bucket-name:local-test-bucket}") String bucketName) {
        this.s3Presigner = s3Presigner;
        this.storageType = storageType;
        this.localUploadDir = localUploadDir;
        this.baseUrl = baseUrl;
        this.bucketName = bucketName;
    }

    public void validateDocumentMetadata(String fileName, String contentType, Long fileSizeBytes) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("fileName is required");
        }
        if (contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException("contentType is required");
        }
        String normalizedType = contentType.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_CONTENT_TYPES.contains(normalizedType)) {
            throw new IllegalArgumentException("Invalid file type. Only PDF and JPG files are allowed.");
        }

        String lowerName = fileName.trim().toLowerCase(Locale.ROOT);
        boolean validExtension = ALLOWED_EXTENSIONS.stream().anyMatch(lowerName::endsWith);
        if (!validExtension) {
            throw new IllegalArgumentException("Invalid file extension. Allowed extensions: .pdf, .jpg, .jpeg");
        }

        if ((normalizedType.equals("application/pdf") && !lowerName.endsWith(".pdf"))
                || ((normalizedType.equals("image/jpeg") || normalizedType.equals("image/jpg"))
                    && !(lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")))) {
            throw new IllegalArgumentException("File extension does not match contentType");
        }

        if (fileSizeBytes == null || fileSizeBytes <= 0) {
            throw new IllegalArgumentException("fileSizeBytes must be greater than 0");
        }
        if (fileSizeBytes >= MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("File size must be less than 5MB");
        }
    }

    public Map<String, Object> generateDocumentPresignedUrl(
            String fileName,
            String contentType,
            Long fileSizeBytes,
            Long employeeId) {
        validateDocumentMetadata(fileName, contentType, fileSizeBytes);

        String safeFileName = fileName.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
        String normalizedContentType = contentType.trim().toLowerCase(Locale.ROOT).equals("image/jpg")
                ? "image/jpeg"
                : contentType.trim().toLowerCase(Locale.ROOT);

        String folder = employeeId != null ? "documents/emp-" + employeeId + "/" : "documents/general/";
        String objectKey = folder + UUID.randomUUID() + "_" + safeFileName;

        if ("local".equalsIgnoreCase(storageType)) {
            String uploadUrl = baseUrl + "/api/v1/s3/documents/local-upload?key=" + objectKey;
            String fileUrl = baseUrl + "/uploads/" + objectKey;
            return Map.of(
                    "uploadUrl", uploadUrl,
                    "fileUrl", fileUrl,
                    "objectKey", objectKey,
                    "storageType", "local",
                    "expiresInMinutes", PRESIGNED_EXPIRY_MINUTES
            );
        }

        PutObjectRequest objectRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(objectKey)
                .contentType(normalizedContentType)
                .contentLength(fileSizeBytes)
                .build();

        PresignedPutObjectRequest presignedRequest = s3Presigner.presignPutObject(r -> r
                .signatureDuration(Duration.ofMinutes(PRESIGNED_EXPIRY_MINUTES))
                .putObjectRequest(objectRequest)
        );

        String uploadUrl = presignedRequest.url().toString();
        String fileUrl = uploadUrl.contains("?") ? uploadUrl.substring(0, uploadUrl.indexOf("?")) : uploadUrl;

        return Map.of(
                "uploadUrl", uploadUrl,
                "fileUrl", fileUrl,
                "objectKey", objectKey,
                "storageType", "s3",
                "expiresInMinutes", PRESIGNED_EXPIRY_MINUTES
        );
    }

    public String saveLocalDocument(String objectKey, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Document file is required");
        }
        validateDocumentMetadata(file.getOriginalFilename(), file.getContentType(), file.getSize());

        Path basePath = Paths.get(localUploadDir).toAbsolutePath().normalize();
        Path targetPath = basePath.resolve(objectKey).normalize();
        if (!targetPath.startsWith(basePath)) {
            throw new IllegalArgumentException("Invalid object key path");
        }

        Files.createDirectories(targetPath.getParent());
        Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);
        return baseUrl + "/uploads/" + objectKey;
    }
}