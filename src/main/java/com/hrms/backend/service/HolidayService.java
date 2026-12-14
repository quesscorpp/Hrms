package com.hrms.backend.service;

import com.hrms.backend.entity.Holiday;

import java.time.LocalDate;
import java.util.List;

public interface HolidayService {

    Holiday createHoliday(Long organizationId, Holiday holiday);

    Holiday getHolidayById(Long holidayId);

    List<Holiday> getHolidaysByOrganization(Long organizationId);

    List<Holiday> getActiveHolidaysByOrganization(Long organizationId);

    Holiday updateHoliday(Long holidayId, Holiday holidayDetails);

    void deactivateHoliday(Long holidayId);

    void deleteHoliday(Long holidayId);

    List<Holiday> getHolidaysBetweenDates(Long organizationId, LocalDate startDate, LocalDate endDate);
}