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
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates that a supplied language tag matches a BCP 47 tag with a valid ISO language subtag.
 */
@Documented
@Constraint(validatedBy = ValidLanguageTag.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidLanguageTag {

    String message() default "Preferred language must be a valid BCP 47 language tag";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidLanguageTag, String> {

        private static final Pattern TAG_PATTERN =
                Pattern.compile("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*$");
        private static final Set<String> ISO_LANGUAGES = Set.of(Locale.getISOLanguages());

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null || value.isBlank()) {
                return true;
            }
            String trimmed = value.trim();
            if (!TAG_PATTERN.matcher(trimmed).matches()) {
                return false;
            }
            String primaryLanguage = trimmed.split("-", 2)[0].toLowerCase(Locale.ROOT);
            return ISO_LANGUAGES.contains(primaryLanguage);
        }
    }
}
