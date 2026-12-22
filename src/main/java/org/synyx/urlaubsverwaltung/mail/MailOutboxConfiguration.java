package org.synyx.urlaubsverwaltung.mail;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.synyx.urlaubsverwaltung.config.ScheduleLocking;
import org.synyx.urlaubsverwaltung.tenancy.configuration.single.ConditionalOnSingleTenantMode;

import java.time.Duration;

import static org.synyx.urlaubsverwaltung.mail.MailOutboxSender.MAX_RUN_TIME;

// in multi-tenant mode the job is scheduled outside this repository, one run for all tenants
@Configuration
@ConditionalOnSingleTenantMode
class MailOutboxConfiguration implements SchedulingConfigurer {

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
        // a run may use the limit of the whole interval, so no other instance may run within it or within the longest run
        final Duration lockAtLeastFor = sendInterval.compareTo(MAX_RUN_TIME) < 0 ? sendInterval : MAX_RUN_TIME;
        final Runnable sendDue = scheduleLocking.withLock("SendMailOutbox", this::sendDue, MAX_RUN_TIME, lockAtLeastFor);

        taskRegistrar.setScheduler(taskScheduler);
        taskRegistrar.addFixedDelayTask(new FixedDelayTask(sendDue, sendInterval, sendInterval));
    }

    private void sendDue() {
        mailOutboxSender.sendDue(mailProperties.getMailsPerSendInterval());
    }
}
