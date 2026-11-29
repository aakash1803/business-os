package com.businessos.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Enables Spring Data JPA auditing backed by {@link SecurityAuditorAware}.
 * Disabled under the offline "test" profile where Hibernate JPA auto-configuration is excluded.
 */
@Configuration
@Profile("!test")
@EnableJpaAuditing(auditorAwareRef = "auditorProvider")
public class JpaAuditingConfig {
}
