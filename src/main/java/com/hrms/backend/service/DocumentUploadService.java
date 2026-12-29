package com.hrms.backend.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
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
        String normalizedType = normalizeContentType(contentType);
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

    public void validateDocumentContent(MultipartFile file) throws IOException {
        validateAndReadDocumentContent(file);
    }

    private byte[] validateAndReadDocumentContent(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Document file is required");
        }
        validateDocumentMetadata(file.getOriginalFilename(), file.getContentType(), file.getSize());

        byte[] bytes = file.getBytes();
        if (bytes.length == 0) {
            throw new IllegalArgumentException("Uploaded file is empty");
        }
        if (bytes.length >= MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("File size must be less than 5MB");
        }
        if (hasBlockedExecutableOrArchiveSignature(bytes)) {
            throw new IllegalArgumentException("Executable or unsupported binary content is not allowed.");
        }

        String normalizedType = normalizeContentType(file.getContentType());
        if ("application/pdf".equals(normalizedType)) {
            validatePdfContent(bytes);
        } else if ("image/jpeg".equals(normalizedType) || "image/jpg".equals(normalizedType)) {
            validateJpegContent(bytes);
        }

        return bytes;
    }

    private String normalizeContentType(String contentType) {
        String normalized = contentType.trim().toLowerCase(Locale.ROOT);
        int paramIdx = normalized.indexOf(';');
        if (paramIdx >= 0) {
            normalized = normalized.substring(0, paramIdx).trim();
        }
        return normalized;
    }

    private boolean hasBlockedExecutableOrArchiveSignature(byte[] bytes) {
        // Windows PE/DOS executable ("MZ")
        if (bytes.length >= 2 && bytes[0] == 0x4D && bytes[1] == 0x5A) {
            return true;
        }
        // Linux ELF binary (0x7F 'E' 'L' 'F')
        if (bytes.length >= 4
                && (bytes[0] & 0xFF) == 0x7F
                && bytes[1] == 'E' && bytes[2] == 'L' && bytes[3] == 'F') {
            return true;
        }
        // Mach-O 32/64-bit, universal binary / Java class, ZIP/JAR/Office, OLE/MSI
        if (bytes.length >= 4) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            int b2 = bytes[2] & 0xFF;
            int b3 = bytes[3] & 0xFF;

            boolean machOOrClass =
                    (b0 == 0xFE && b1 == 0xED && b2 == 0xFA && (b3 == 0xCE || b3 == 0xCF))
                    || ((b0 == 0xCE || b0 == 0xCF) && b1 == 0xFA && b2 == 0xED && b3 == 0xFE)
                    || (b0 == 0xCA && b1 == 0xFE && b2 == 0xBA && b3 == 0xBE);
            if (machOOrClass) {
                return true;
            }
            if (b0 == 0x50 && b1 == 0x4B && b2 == 0x03 && b3 == 0x04) {
                return true;
            }
            if (b0 == 0xD0 && b1 == 0xCF && b2 == 0x11 && b3 == 0xE0) {
                return true;
            }
        }
        // Shell/script shebang ("#!")
        return bytes.length >= 2 && bytes[0] == '#' && bytes[1] == '!';
    }

    private void validatePdfContent(byte[] bytes) {
        if (bytes.length < 10) {
            throw new IllegalArgumentException("Invalid or corrupted PDF file.");
        }
        boolean hasPdfHeader =
                bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-'
                && (bytes[5] == '1' || bytes[5] == '2')
                && bytes[6] == '.'
                && bytes[7] >= '0' && bytes[7] <= '9';
        if (!hasPdfHeader) {
            throw new IllegalArgumentException("Invalid or corrupted PDF file.");
        }

        int tailStart = Math.max(0, bytes.length - 2048);
        String tail = new String(bytes, tailStart, bytes.length - tailStart, StandardCharsets.ISO_8859_1);
        if (!tail.contains("%%EOF")) {
            throw new IllegalArgumentException("Invalid or corrupted PDF file.");
        }

        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        if (!text.contains("obj") || !text.contains("endobj") || !text.contains("startxref")) {
            throw new IllegalArgumentException("Invalid or corrupted PDF file.");
        }
    }

    private void validateJpegContent(byte[] bytes) {
        if (bytes.length < 4
                || (bytes[0] & 0xFF) != 0xFF
                || (bytes[1] & 0xFF) != 0xD8
                || (bytes[2] & 0xFF) != 0xFF) {
            throw new IllegalArgumentException("Invalid or corrupted JPG file.");
        }

        int end = bytes.length - 1;
        while (end >= 1 && (bytes[end] == 0x00 || (bytes[end] & 0xFF) <= 0x20)) {
            end--;
        }
        if (end < 3 || (bytes[end - 1] & 0xFF) != 0xFF || (bytes[end] & 0xFF) != 0xD9) {
            throw new IllegalArgumentException("Invalid or corrupted JPG file.");
        }

        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (iis == null) {
                throw new IllegalArgumentException("Invalid or corrupted JPG file.");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("jpeg");
            if (!readers.hasNext()) {
                return;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                if (reader.getWidth(0) <= 0 || reader.getHeight(0) <= 0) {
                    throw new IllegalArgumentException("Invalid or corrupted JPG file.");
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException | IndexOutOfBoundsException ex) {
            throw new IllegalArgumentException("Invalid or corrupted JPG file.", ex);
        }
    }

    public Map<String, Object> generateDocumentPresignedUrl(
            String fileName,
            String contentType,
            Long fileSizeBytes,
            Long employeeId) {
        validateDocumentMetadata(fileName, contentType, fileSizeBytes);

        String safeFileName = fileName.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
        String rawNormalized = normalizeContentType(contentType);
        String normalizedContentType = "image/jpg".equals(rawNormalized) ? "image/jpeg" : rawNormalized;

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
        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalArgumentException("Invalid object key path");
        }
        byte[] fileBytes = validateAndReadDocumentContent(file);

        Path basePath = Paths.get(localUploadDir).toAbsolutePath().normalize();
        Path targetPath = basePath.resolve(objectKey).normalize();
        if (!targetPath.startsWith(basePath) || targetPath.equals(basePath)) {
            throw new IllegalArgumentException("Invalid object key path");
        }

        Files.createDirectories(targetPath.getParent());
        Files.write(targetPath, fileBytes);
        return baseUrl + "/uploads/" + objectKey;
    }
}