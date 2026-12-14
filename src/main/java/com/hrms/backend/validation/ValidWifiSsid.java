package com.hrms.backend.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.*;

@Documented
@Constraint(validatedBy = WifiSsidValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidWifiSsid {
    String message() default "Invalid Wi-Fi SSID: must be 1 to 32 printable ASCII characters without leading/trailing whitespace";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}