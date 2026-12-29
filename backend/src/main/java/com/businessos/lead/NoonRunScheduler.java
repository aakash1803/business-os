package com.businessos.lead;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Checks every few minutes whether any business has reached its noon cut-off. */
@Configuration
@EnableScheduling
@Profile("!test")
public class NoonRunScheduler {

    private static final Logger log = LoggerFactory.getLogger(NoonRunScheduler.class);

    private final LeadSettingsRepository settingsRepository;
    private final DailyListService dailyListService;

    private final boolean automatic;

    public NoonRunScheduler(
            LeadSettingsRepository settingsRepository,
            DailyListService dailyListService,
            @Value("${app.leads.auto-distribution:false}") boolean automatic) {
        this.automatic = automatic;
        this.settingsRepository = settingsRepository;
        this.dailyListService = dailyListService;
    }

    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT1M")
    void run() {
        if (!automatic) {
            return;
        }
        Instant now = Instant.now();
        settingsRepository.findTenantsWithLeads().forEach(tenantId -> {
            try {
                dailyListService.runNoonIfDue(tenantId, now);
            } catch (RuntimeException exception) {
                // One business failing must not stop the others; the next run tries again.
                log.error("Noon lead run failed for tenant {}", tenantId, exception);
            }
        });
    }
}
