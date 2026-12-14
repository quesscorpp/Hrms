package com.hrms.backend.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.*;

@Documented
@Constraint(validatedBy = PanValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPan {
    String message() default "Invalid PAN format: must be 10 characters matching AAAAA9999A (e.g., ABCDE1234F)";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}