package org.synyx.urlaubsverwaltung.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.concurrent.SimpleAsyncTaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.scheduling.support.SimpleTriggerContext;

import javax.sql.DataSource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class SchedulerConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
        .withPropertyValues("spring.threads.virtual.enabled=true")
        .withBean(DataSource.class, () -> mock(DataSource.class))
        .withUserConfiguration(SchedulerConfiguration.class)
        .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class));

    @ParameterizedTest
    @CsvSource({
        "2026-01-15T00:00:00Z, 2026-01-15T06:00:00Z",
        "2026-07-15T00:00:00Z, 2026-07-15T05:00:00Z"
    })
    void runsCronAtTheSameLocalTimeInWinterAndSummer(Instant now, Instant expectedExecution) {
        contextRunner.withPropertyValues("uv.scheduling.time-zone=Europe/Berlin").run(context -> {
            final ZoneId zone = context.getBean(SimpleAsyncTaskScheduler.class).getClock().getZone();

            final SimpleTriggerContext triggerContext = new SimpleTriggerContext(Clock.fixed(now, zone));
            assertThat(new CronTrigger("0 0 7 * * *").nextExecution(triggerContext)).isEqualTo(expectedExecution);
        });
    }

    @Test
    void usesTheTimeZoneWithoutVirtualThreads() {
        contextRunner.withPropertyValues("spring.threads.virtual.enabled=false", "uv.scheduling.time-zone=Asia/Tokyo").run(context ->
            assertThat(context.getBean(ThreadPoolTaskScheduler.class).getClock().getZone()).isEqualTo(ZoneId.of("Asia/Tokyo")));
    }

    @Test
    void usesTheTimeZoneOfTheSystemByDefault() {
        contextRunner.run(context ->
            assertThat(context.getBean(SimpleAsyncTaskScheduler.class).getClock().getZone()).isEqualTo(ZoneId.systemDefault()));
    }

    @Test
    void failsToStartWithUnknownTimeZone() {
        contextRunner.withPropertyValues("uv.scheduling.time-zone=Europe/Karlsruhe").run(context ->
            assertThat(context).hasFailed());
    }
}
