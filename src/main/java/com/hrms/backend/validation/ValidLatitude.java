package com.hrms.backend.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.*;

@Documented
@Constraint(validatedBy = LatitudeValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidLatitude {
    String message() default "Invalid GPS latitude: must be a valid number between -90.0 and 90.0";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}