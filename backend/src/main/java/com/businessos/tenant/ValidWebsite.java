package com.businessos.tenant;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.net.URI;
import org.springframework.util.StringUtils;

/**
 * Validates that a supplied website value is an HTTP or HTTPS URL with a valid host.
 */
@Documented
@Constraint(validatedBy = ValidWebsite.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidWebsite {

    String message() default "Website must be a valid http:// or https:// URL";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidWebsite, String> {

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null || value.isEmpty()) {
                return true;
            }
            if (value.isBlank()) {
                return false;
            }
            try {
                URI uri = URI.create(value.trim());
                String scheme = uri.getScheme();
                return scheme != null
                        && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                        && StringUtils.hasText(uri.getHost());
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }
    }
}
