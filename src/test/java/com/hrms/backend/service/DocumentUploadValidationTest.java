package com.hrms.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class DocumentUploadValidationTest {

    @TempDir
    Path tempDir;

    private DocumentUploadService uploadService;

    @BeforeEach
    void setUp() {
        uploadService = new DocumentUploadService(
                mock(S3Presigner.class),
                "local",
                tempDir.toString(),
                "http://localhost:8080",
                "local-test-bucket"
        );
    }

    private byte[] validMinimalPdfBytes() {
        String pdf = "%PDF-1.4\n"
                + "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n"
                + "2 0 obj\n<< /Type /Pages /Kids [] /Count 0 >>\nendobj\n"
                + "xref\n0 3\n0000000000 65535 f \n"
                + "trailer\n<< /Size 3 /Root 1 0 R >>\n"
                + "startxref\n109\n%%EOF\n";
        return pdf.getBytes(StandardCharsets.ISO_8859_1);
    }

    private byte[] validMinimalJpgBytes() throws IOException {
        BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(img, "jpg", baos));
        return baos.toByteArray();
    }

    @Test
    void validPdfAndJpg_acceptedAndSavedLocally() throws Exception {
        MockMultipartFile pdf = new MockMultipartFile(
                "file", "offer.pdf", "application/pdf", validMinimalPdfBytes());
        MockMultipartFile jpg = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", validMinimalJpgBytes());

        assertDoesNotThrow(() -> uploadService.validateDocumentContent(pdf));
        assertDoesNotThrow(() -> uploadService.validateDocumentContent(jpg));

        String savedUrl = uploadService.saveLocalDocument("documents/emp-1/offer.pdf", pdf);
        assertEquals("http://localhost:8080/uploads/documents/emp-1/offer.pdf", savedUrl);
        assertTrue(Files.exists(tempDir.resolve("documents/emp-1/offer.pdf")));
    }

    @Test
    void disguisedWindowsExecutableAsPdf_rejected() {
        byte[] peHeader = new byte[]{0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00};
        MockMultipartFile disguised = new MockMultipartFile(
                "file", "disguised.pdf", "application/pdf", peHeader);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> uploadService.validateDocumentContent(disguised));
        assertTrue(ex.getMessage().contains("Executable"));
    }

    @Test
    void disguisedElfAndShellScriptAsPdf_rejected() {
        byte[] elfHeader = new byte[]{0x7F, 'E', 'L', 'F', 0x02, 0x01, 0x01, 0x00};
        MockMultipartFile elf = new MockMultipartFile(
                "file", "elf.pdf", "application/pdf", elfHeader);
        MockMultipartFile script = new MockMultipartFile(
                "file", "script.pdf", "application/pdf", "#!/bin/sh\necho test\n".getBytes(StandardCharsets.UTF_8));

        assertThrows(IllegalArgumentException.class, () -> uploadService.validateDocumentContent(elf));
        assertThrows(IllegalArgumentException.class, () -> uploadService.validateDocumentContent(script));
    }

    @Test
    void emptyAndCorruptedPdf_rejected() {
        MockMultipartFile empty = new MockMultipartFile(
                "file", "empty.pdf", "application/pdf", new byte[0]);
        MockMultipartFile plainText = new MockMultipartFile(
                "file", "corrupted.pdf", "application/pdf", "not a real pdf".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile truncated = new MockMultipartFile(
                "file", "truncated.pdf", "application/pdf", "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n".getBytes(StandardCharsets.ISO_8859_1));

        assertThrows(IllegalArgumentException.class, () -> uploadService.validateDocumentContent(empty));
        assertThrows(IllegalArgumentException.class, () -> uploadService.validateDocumentContent(plainText));
        assertThrows(IllegalArgumentException.class, () -> uploadService.validateDocumentContent(truncated));
    }

    @Test
    void corruptedJpgUnsupportedTxtAndOversizedPdf_rejected() {
        MockMultipartFile fakeJpg = new MockMultipartFile(
                "file", "broken.jpg", "image/jpeg", "not a jpeg".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile txt = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));
        byte[] fiveMb = new byte[(int) DocumentUploadService.MAX_FILE_SIZE_BYTES];
        MockMultipartFile oversized = new MockMultipartFile(
                "file", "huge.pdf", "application/pdf", fiveMb);

        assertThrows(IllegalArgumentException.class, () -> uploadService.validateDocumentContent(fakeJpg));
        assertThrows(IllegalArgumentException.class, () -> uploadService.validateDocumentContent(txt));
        assertThrows(IllegalArgumentException.class, () -> uploadService.validateDocumentContent(oversized));
    }
}