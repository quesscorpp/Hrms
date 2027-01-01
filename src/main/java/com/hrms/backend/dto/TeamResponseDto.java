package com.hrms.backend.dto;

import java.util.List;

public record TeamResponseDto(
        Long id,
        String name,
        String description,
        Long departmentId,
        String departmentName,
        Long leadEmployeeId,
        NamedRefDto lead,
        List<NamedRefDto> members,
        List<NamedRefDto> projects
) {}