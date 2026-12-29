package com.businessos.lead;

import java.util.Optional;
import java.util.regex.Pattern;

/** One stored form for phone numbers, so the same number is always recognised. */
final class PhoneNumbers {

    private static final Pattern INDIAN_MOBILE = Pattern.compile("(?:\\+?91|0)?([6-9][0-9]{9})");
    private static final Pattern INTERNATIONAL = Pattern.compile("\\+[1-9][0-9]{7,14}");

    private PhoneNumbers() {}

    static Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String compact = raw.replaceAll("[\\s().-]", "");
        var indian = INDIAN_MOBILE.matcher(compact);
        if (indian.matches()) {
            return Optional.of("+91" + indian.group(1));
        }
        return INTERNATIONAL.matcher(compact).matches() && !compact.startsWith("+91")
                ? Optional.of(compact)
                : Optional.empty();
    }

    /** The digits used to look up numbers that were stored as typed. */
    static String lastTenDigits(String normalized) {
        String digits = normalized.substring(1);
        return digits.length() <= 10 ? digits : digits.substring(digits.length() - 10);
    }
}
