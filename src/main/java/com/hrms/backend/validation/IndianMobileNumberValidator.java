
package com.hrms.backend.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.regex.Pattern;

public class IndianMobileNumberValidator
        implements ConstraintValidator<ValidIndianMobileNumber, String> {

    private static final Pattern MOBILE_PATTERN =
            Pattern.compile("^[6-9][0-9]{9}$");

    @Override
    public boolean isValid(
            String mobileNumber,
            ConstraintValidatorContext context) {

        // Optional field: null or blank is allowed
        if (mobileNumber == null || mobileNumber.isBlank()) {
            return true;
        }

        return MOBILE_PATTERN.matcher(mobileNumber).matches();
    }
}
