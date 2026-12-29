package com.businessos.tenant;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** The date and timezone a business works by. */
@Component
@Profile("!test")
public class BusinessClock {

    /** Used while a business still has the untouched UTC default: businesses here are in India. */
    private static final String LOCAL_TIMEZONE = "Asia/Kolkata";

    private final TenantConfigurationRepository configurationRepository;

    public BusinessClock(TenantConfigurationRepository configurationRepository) {
        this.configurationRepository = configurationRepository;
    }

    public ZoneId zoneOf(UUID tenantId) {
        return ZoneId.of(configurationRepository.findByTenantId(tenantId)
                .map(TenantConfiguration::getTimezone)
                .filter(value -> !TenantService.DEFAULT_TIMEZONE.equals(value))
                .orElse(LOCAL_TIMEZONE));
    }

    public LocalDate today(UUID tenantId) {
        return LocalDate.now(zoneOf(tenantId));
    }
}
