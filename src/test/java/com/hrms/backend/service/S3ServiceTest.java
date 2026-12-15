package com.hrms.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class S3ServiceTest {

    @TempDir
    Path tempDir;

    private S3Service service;

    @BeforeEach
    void setUp() {
        service = new S3Service();
        ReflectionTestUtils.setField(service, "storageType", "local");
        ReflectionTestUtils.setField(service, "localUploadDir", tempDir.toString());
        ReflectionTestUtils.setField(service, "baseUrl", "http://localhost:8080");
        ReflectionTestUtils.setField(service, "bucketName", "test-bucket");
        ReflectionTestUtils.setField(service, "region", "ap-south-1");
    }

    @Test
    void uploadResumeLogoAndDownloadLocalFile() throws IOException {
        MockMultipartFile pdfFile = new MockMultipartFile(
                "file", "my resume (1).pdf", "application/pdf", "PDF_DATA".getBytes(StandardCharsets.UTF_8));
        String resumeUrl = service.uploadResume(pdfFile);
        assertTrue(resumeUrl.startsWith("http://localhost:8080/uploads/resumes/"));
        assertTrue(resumeUrl.endsWith("_my_resume__1_.pdf"));

        S3Service.DownloadedFile downloaded = service.downloadFile(resumeUrl);
        assertArrayEquals("PDF_DATA".getBytes(StandardCharsets.UTF_8), downloaded.bytes());
        assertEquals("application/pdf", downloaded.contentType());
        assertTrue(downloaded.fileName().endsWith("_my_resume__1_.pdf"));

        MockMultipartFile logoFile = new MockMultipartFile(
                "file", "logo.png", "image/png", "PNG_DATA".getBytes(StandardCharsets.UTF_8));
        String logoUrl = service.uploadLogo(logoFile);
        assertTrue(logoUrl.contains("/uploads/logos/"));
    }

    @Test
    void generatePresignedUrl_andDownloadErrors() {
        assertNull(service.generatePresignedUrl(null));
        assertNull(service.generatePresignedUrl(""));

        assertEquals("http://localhost:8080/uploads/resumes/a.pdf",
                service.generatePresignedUrl("http://localhost:8080/uploads/resumes/a.pdf"));
        assertEquals("http://localhost:8080/uploads/resumes/a.pdf",
                service.generatePresignedUrl("/resumes/a.pdf"));

        assertThrows(IOException.class, () -> service.downloadFile(""));
        assertThrows(IOException.class, () -> service.downloadFile("http://localhost:8080/uploads/missing.pdf"));
        assertThrows(IOException.class, () -> service.downloadFile("../../etc/passwd"));
    }
}