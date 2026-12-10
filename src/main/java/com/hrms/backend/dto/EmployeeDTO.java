package com.hrms.backend.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * S-FE1: what the API sends to the frontend for an employee.
 *
 * The {@code Employee} entity is never returned directly any more. The
 * {@link com.hrms.backend.mapper.EmployeeMapper} fills this record, and for
 * non-HR viewers it masks the sensitive fields (PAN, Aadhaar, UAN, PF, ESI,
 * bank account, IFSC).
 *
 * {@code masked} tells the frontend that the sensitive fields are masked, so it
 * can hide edit inputs and must never send a masked value back to the server.
 */
public record EmployeeDTO(
        Long id,
        String employeeCode,
        String firstName,
        String lastName,
        String fullName,
        String email,
        String phone,
        LocalDate dateOfBirth,
        String gender,
        String address,
        String emergencyContactName,
        String emergencyContactPhone,
        String emergencyContactRelation,
        String department,
        String designation,
        String status,
        LocalDate joiningDate,
        String employmentType,
        String reportingManager,
        String state,
        // --- sensitive: masked for non-HR viewers ---
        String panNumber,
        String aadhaarNumber,
        String uanNumber,
        String pfNumber,
        String esiNumber,
        String bankName,
        String accountHolderName,
        String bankAccountNumber,
        /** Old JSON name of bankAccountNumber, kept so the current frontend keeps working. */
        String accountNumber,
        String ifscCode,
        String resumeS3Url,
        OrganizationRef organization,
        ShiftRef shift,
        boolean masked,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    /** Only what the frontend shows (EmployeeViewPage uses organization.name). */
    public record OrganizationRef(Long id, String name) { }

    public record ShiftRef(Long id, String name, LocalTime startTime, LocalTime endTime) { }
}
