
package com.hrms.backend.repository;

import com.hrms.backend.entity.Holiday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface HolidayRepository extends JpaRepository<Holiday, Long> {

    List<Holiday> findByOrganization_IdAndHolidayDateBetweenAndActiveTrue(
            Long organizationId,
            LocalDate startDate,
            LocalDate endDate
    );

    List<Holiday> findByOrganization_Id(Long organizationId);

    List<Holiday> findByOrganization_IdAndActiveTrue(Long organizationId);
}
