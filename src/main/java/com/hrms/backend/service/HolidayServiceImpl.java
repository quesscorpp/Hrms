package com.hrms.backend.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hrms.backend.entity.Holiday;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.HolidayRepository;
import com.hrms.backend.repository.OrganizationRepository;

@Service
@Transactional
public class HolidayServiceImpl implements HolidayService {

    private final HolidayRepository holidayRepository;
    private final OrganizationRepository organizationRepository;

    public HolidayServiceImpl(
            HolidayRepository holidayRepository,
            OrganizationRepository organizationRepository) {
        this.holidayRepository = holidayRepository;
        this.organizationRepository = organizationRepository;
    }

    @Override
    public Holiday createHoliday(Long organizationId, Holiday holiday) {

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Organization not found"));

        holiday.setOrganization(organization);
        holiday.setActive(true);

        return holidayRepository.save(holiday);
    }

    @Override
    @Transactional(readOnly = true)
    public Holiday getHolidayById(Long holidayId) {

        return holidayRepository.findById(holidayId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Holiday not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Holiday> getHolidaysByOrganization(Long organizationId) {

        return holidayRepository.findByOrganization_Id(organizationId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Holiday> getActiveHolidaysByOrganization(Long organizationId) {

        return holidayRepository.findByOrganization_IdAndActiveTrue(organizationId);
    }

    @Override
    public Holiday updateHoliday(Long holidayId, Holiday holidayDetails) {

        Holiday existingHoliday = holidayRepository.findById(holidayId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Holiday not found"));

        existingHoliday.setHolidayDate(holidayDetails.getHolidayDate());
        existingHoliday.setName(holidayDetails.getName());

        return holidayRepository.save(existingHoliday);
    }

    @Override
    public void deactivateHoliday(Long holidayId) {

        Holiday holiday = holidayRepository.findById(holidayId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Holiday not found"));

        holiday.setActive(false);

        holidayRepository.save(holiday);
    }

    @Override
    public void deleteHoliday(Long holidayId) {
        deactivateHoliday(holidayId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Holiday> getHolidaysBetweenDates(
            Long organizationId,
            LocalDate startDate,
            LocalDate endDate) {

        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException(
                    "End date cannot be earlier than start date");
        }

        return holidayRepository
                .findByOrganization_IdAndHolidayDateBetweenAndActiveTrue(
                        organizationId,
                        startDate,
                        endDate
                );
    }
}