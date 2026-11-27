package com.gabrielhalim.paymonitor.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables @Scheduled jobs (gauge refresh now, incident detection in Phase 5).
 * Known limit: with several application instances every instance runs every job.
 * A distributed lock (e.g. ShedLock) would be needed; documented in the README later.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}