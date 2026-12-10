
package com.hrms.backend.service;

import com.hrms.backend.entity.Holiday;

import java.time.LocalDate;
import java.util.List;

public interface HolidayService {

    Holiday createHoliday(Long organizationId, Holiday holiday);

    List<Holiday> getHolidaysByOrganization(Long organizationId);

    List<Holiday> getActiveHolidaysByOrganization(Long organizationId);

    Holiday updateHoliday(Long holidayId, Holiday holiday);

    void deactivateHoliday(Long holidayId);

    List<Holiday> getHolidaysBetweenDates(
            Long organizationId,
            LocalDate startDate,
            LocalDate endDate
    );
}
