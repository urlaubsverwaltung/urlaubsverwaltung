package org.synyx.urlaubsverwaltung.mail;

import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockingTaskExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.synyx.urlaubsverwaltung.config.ScheduleLocking;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsSecondArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailOutboxConfigurationTest {

    private MailOutboxConfiguration sut;

    @Mock
    private MailOutboxSender mailOutboxSender;
    @Mock
    private ScheduleLocking scheduleLocking;
    @Mock
    private TaskScheduler taskScheduler;
    @Mock
    private LockingTaskExecutor lockingTaskExecutor;

    @BeforeEach
    void setUp() {
        sut = new MailOutboxConfiguration(new MailProperties(), mailOutboxSender, scheduleLocking, taskScheduler);
    }

    @Test
    void sendsTheBudgetOfOneIntervalEveryTenSecondsUnderALock() {
        when(scheduleLocking.withLock(eq("SendMailOutbox"), any(Runnable.class), eq(Duration.ofMinutes(15)), eq(Duration.ofSeconds(10))))
            .thenAnswer(returnsSecondArg());

        final ScheduledTaskRegistrar taskRegistrar = new ScheduledTaskRegistrar();
        sut.configureTasks(taskRegistrar);

        final List<IntervalTask> fixedDelayTasks = taskRegistrar.getFixedDelayTaskList();
        assertThat(fixedDelayTasks).hasSize(1);
        final IntervalTask task = fixedDelayTasks.getFirst();
        assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofSeconds(10));
        assertThat(task.getInitialDelayDuration()).isEqualTo(Duration.ofSeconds(10));

        task.getRunnable().run();
        verify(mailOutboxSender).sendDue(100);
    }

    @Test
    void holdsTheLockNoLongerThanAllowedForALongInterval() {
        final MailProperties mailProperties = new MailProperties();
        mailProperties.setSendInterval(Duration.ofHours(1));
        sut = new MailOutboxConfiguration(mailProperties, mailOutboxSender, new ScheduleLocking(lockingTaskExecutor), taskScheduler);

        final ScheduledTaskRegistrar taskRegistrar = new ScheduledTaskRegistrar();
        sut.configureTasks(taskRegistrar);
        taskRegistrar.getFixedDelayTaskList().getFirst().getRunnable().run();

        final ArgumentCaptor<LockConfiguration> lockCaptor = ArgumentCaptor.forClass(LockConfiguration.class);
        verify(lockingTaskExecutor).executeWithLock(any(Runnable.class), lockCaptor.capture());
        assertThat(lockCaptor.getValue().getLockAtLeastFor()).isEqualTo(Duration.ofMinutes(15));
    }
}
