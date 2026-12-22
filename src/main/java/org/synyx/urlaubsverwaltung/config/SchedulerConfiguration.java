package org.synyx.urlaubsverwaltung.config;

import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.task.SimpleAsyncTaskSchedulerCustomizer;
import org.springframework.boot.task.ThreadPoolTaskSchedulerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import javax.sql.DataSource;
import java.time.Clock;

@EnableScheduling
@Configuration
@EnableConfigurationProperties(SchedulerProperties.class)
class SchedulerConfiguration {

    @Bean
    LockProvider lockProvider(final DataSource dataSource) {
        return new JdbcTemplateLockProvider(dataSource);
    }

    @Bean
    ScheduleLocking scheduleLocking(final LockProvider lockProvider) {
        return new ScheduleLocking(new DefaultLockingTaskExecutor(lockProvider));
    }

    /**
     * A cron expression without a time zone of its own is evaluated in the time zone of the scheduler's clock.
     */
    @Bean
    @ConditionalOnProperty("uv.scheduling.time-zone")
    SimpleAsyncTaskSchedulerCustomizer cronTimeZoneCustomizer(SchedulerProperties schedulerProperties) {
        return taskScheduler -> taskScheduler.setClock(Clock.system(schedulerProperties.timeZone()));
    }

    /**
     * Same as {@link #cronTimeZoneCustomizer} for the scheduler that is used when virtual threads are disabled.
     */
    @Bean
    @ConditionalOnProperty("uv.scheduling.time-zone")
    ThreadPoolTaskSchedulerCustomizer threadPoolCronTimeZoneCustomizer(SchedulerProperties schedulerProperties) {
        return taskScheduler -> taskScheduler.setClock(Clock.system(schedulerProperties.timeZone()));
    }
}
