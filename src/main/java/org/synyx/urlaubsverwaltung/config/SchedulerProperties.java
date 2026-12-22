package org.synyx.urlaubsverwaltung.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.ZoneId;

/**
 * Settings of all scheduled jobs.
 *
 * @param timeZone time zone of the cron expressions, e.g. {@code Europe/Berlin}, so that the jobs run at the same local
 *                 time in summer and winter. Leave it out to use the time zone of the system.
 */
@ConfigurationProperties("uv.scheduling")
record SchedulerProperties(ZoneId timeZone) {
}
