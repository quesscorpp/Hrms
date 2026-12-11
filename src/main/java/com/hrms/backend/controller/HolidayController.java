package com.hrms.backend.controller;

import com.hrms.backend.entity.Holiday;
import com.hrms.backend.service.HolidayService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/holidays")
@CrossOrigin(originPatterns = "*")
public class HolidayController {

    private final HolidayService holidayService;

    public HolidayController(HolidayService holidayService) {
        this.holidayService = holidayService;
    }

    @PostMapping
    public ResponseEntity<?> createHoliday(
            @RequestParam Long organizationId,
            @RequestBody Holiday holiday) {

        try {
            Holiday savedHoliday =
                    holidayService.createHoliday(organizationId, holiday);

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(savedHoliday);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<List<Holiday>> getHolidays(
            @RequestParam Long organizationId) {

        return ResponseEntity.ok(
                holidayService.getHolidaysByOrganization(organizationId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getHolidayById(@PathVariable Long id) {

        try {
            return ResponseEntity.ok(holidayService.getHolidayById(id));

        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping("/active")
    public ResponseEntity<List<Holiday>> getActiveHolidays(
            @RequestParam Long organizationId) {

        return ResponseEntity.ok(
                holidayService.getActiveHolidaysByOrganization(organizationId));
    }

    @GetMapping("/range")
    public ResponseEntity<?> getHolidaysBetweenDates(
            @RequestParam Long organizationId,
            @RequestParam LocalDate startDate,
            @RequestParam LocalDate endDate) {

        try {
            return ResponseEntity.ok(
                    holidayService.getHolidaysBetweenDates(
                            organizationId, startDate, endDate));

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", e.getMessage()));
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateHoliday(
            @PathVariable Long id,
            @RequestBody Holiday holiday) {

        try {
            return ResponseEntity.ok(
                    holidayService.updateHoliday(id, holiday));

        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", e.getMessage()));
        }
    }

    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<?> deactivateHoliday(@PathVariable Long id) {

        try {
            holidayService.deactivateHoliday(id);

            return ResponseEntity.ok(
                    Map.of("message", "Holiday deactivated successfully"));

        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteHoliday(@PathVariable Long id) {

        try {
            holidayService.deleteHoliday(id);

            return ResponseEntity.ok(
                    Map.of("message", "Holiday deleted successfully"));

        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", e.getMessage()));
        }
    }
}