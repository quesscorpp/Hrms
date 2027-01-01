package com.hrms.backend.dto;

import java.time.LocalDate;
import java.util.List;

public record TeamCalendarEntryDto(
        Long id,
        Long employeeId,
        String employeeCode,
        String employeeName,
        String department,
        String designation,
        String leaveType,
        LocalDate startDate,
        LocalDate endDate,
        Double totalDays,
        String status,
        List<NamedRefDto> teams,
        List<NamedRefDto> projects
) {}