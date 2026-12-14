package com.hrms.backend.service;

public record DocumentUploadedEvent(
        Long documentId,
        String fileUrl,
        String fileName,
        String contentType,
        String ownerType,
        String ownerName,
        String email,
        String storageType
) {
}