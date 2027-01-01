package com.hrms.backend.dto;

public record ProjectResponseDto(
        Long id,
        String name,
        String code,
        String description,
        String status,
        Long teamId,
        String teamName,
        Long departmentId,
        String departmentName
) {}