package com.hrms.backend.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.*;

@Documented
@Constraint(validatedBy = LongitudeValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidLongitude {
    String message() default "Invalid GPS longitude: must be a valid number between -180.0 and 180.0";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}