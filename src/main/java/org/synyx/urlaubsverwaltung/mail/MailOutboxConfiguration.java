package org.synyx.urlaubsverwaltung.mail;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.synyx.urlaubsverwaltung.config.ScheduleLocking;
import org.synyx.urlaubsverwaltung.tenancy.configuration.single.ConditionalOnSingleTenantMode;

import java.time.Duration;

// in multi-tenant mode the job is scheduled outside this repository, one run for all tenants
@Configuration
@ConditionalOnSingleTenantMode
class MailOutboxConfiguration implements SchedulingConfigurer {

    private static final Duration LOCK_AT_MOST_FOR = Duration.ofMinutes(15);

    private final MailProperties mailProperties;
    private final MailOutboxSender mailOutboxSender;
    private final ScheduleLocking scheduleLocking;
    private final TaskScheduler taskScheduler;

    MailOutboxConfiguration(MailProperties mailProperties, MailOutboxSender mailOutboxSender, ScheduleLocking scheduleLocking, TaskScheduler taskScheduler) {
        this.mailProperties = mailProperties;
        this.mailOutboxSender = mailOutboxSender;
        this.scheduleLocking = scheduleLocking;
        this.taskScheduler = taskScheduler;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar taskRegistrar) {
        final Duration sendInterval = mailProperties.getSendInterval();
        // each run sends the mails of a whole interval, so no other instance may run within it
        final Duration lockAtLeastFor = sendInterval.compareTo(LOCK_AT_MOST_FOR) < 0 ? sendInterval : LOCK_AT_MOST_FOR;
        final Runnable sendDue = scheduleLocking.withLock("SendMailOutbox", this::sendDue, LOCK_AT_MOST_FOR, lockAtLeastFor);

        taskRegistrar.setScheduler(taskScheduler);
        taskRegistrar.addFixedDelayTask(new FixedDelayTask(sendDue, sendInterval, sendInterval));
    }

    private void sendDue() {
        mailOutboxSender.sendDue(mailProperties.getMailsPerSendInterval());
    }
}
