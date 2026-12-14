package com.hrms.backend.validation;

import com.hrms.backend.dto.CheckInRequest;
import com.hrms.backend.entity.Employee;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class StrictDataValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void validGpsAndWifiSsidPassValidation() {
        CheckInRequest req = new CheckInRequest();
        req.setEmployeeId(1L);
        req.setLatitude(17.4486);
        req.setLongitude(78.3908);
        req.setWifiSsid("QuessCorp-Office-5G");
        req.setDeviceId("DEV-S23U-001");

        Set<ConstraintViolation<CheckInRequest>> violations = validator.validate(req);
        assertTrue(violations.isEmpty());
    }

    @Test
    void outOfRangeGpsCoordinatesFailWithSpecificMessages() {
        CheckInRequest req = new CheckInRequest();
        req.setEmployeeId(1L);
        req.setLatitude(95.5);
        req.setLongitude(-190.2);

        Set<ConstraintViolation<CheckInRequest>> violations = validator.validate(req);
        assertEquals(2, violations.size());
        assertTrue(violations.stream().anyMatch(v -> v.getMessage().contains("latitude")));
        assertTrue(violations.stream().anyMatch(v -> v.getMessage().contains("longitude")));
    }

    @Test
    void invalidWifiSsidFailsValidation() {
        CheckInRequest req = new CheckInRequest();
        req.setEmployeeId(1L);
        req.setWifiSsid("  InvalidLeadingSpaceSSID  ");

        Set<ConstraintViolation<CheckInRequest>> violations = validator.validate(req);
        assertEquals(1, violations.size());
        assertTrue(violations.iterator().next().getMessage().contains("Wi-Fi SSID"));
    }

    @Test
    void validAndInvalidPanAndIndianMobileAreValidated() {
        Employee validEmp = new Employee();
        validEmp.setPanNumber("ABCDE1234F");
        validEmp.setPhone("9876543210");
        assertTrue(validator.validate(validEmp).stream().noneMatch(v ->
                v.getPropertyPath().toString().equals("panNumber")
                || v.getPropertyPath().toString().equals("phone")));

        Employee invalidEmp = new Employee();
        invalidEmp.setPanNumber("12345ABCDE");
        invalidEmp.setPhone("1234567890");
        Set<ConstraintViolation<Employee>> violations = validator.validate(invalidEmp);
        assertTrue(violations.stream().anyMatch(v ->
                v.getPropertyPath().toString().equals("panNumber")
                && v.getMessage().contains("Invalid PAN format")));
        assertTrue(violations.stream().anyMatch(v ->
                v.getPropertyPath().toString().equals("phone")));
    }
}