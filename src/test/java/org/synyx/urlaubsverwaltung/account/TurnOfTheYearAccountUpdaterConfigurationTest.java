package org.synyx.urlaubsverwaltung.account;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService;
import org.synyx.urlaubsverwaltung.companyvacation.CompanyVacationService;
import org.synyx.urlaubsverwaltung.config.ScheduleLocking;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsSecondArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TurnOfTheYearAccountUpdaterConfigurationTest {

    @Mock
    private ScheduleLocking scheduleLocking;
    @Mock
    private TaskScheduler taskScheduler;

    @Test
    void updatesAccountsWithGivenCronJobInterval() {

        when(scheduleLocking.withLock(eq("UpdateAccountsForNextPeriod"), any(Runnable.class))).thenAnswer(returnsSecondArg());
        when(scheduleLocking.withLock(eq("CreateMissingAccountsOfThisYear"), any(Runnable.class))).thenAnswer(returnsSecondArg());

        final AccountProperties properties = new AccountProperties();
        final TurnOfTheYearAccountUpdaterService service = mock(TurnOfTheYearAccountUpdaterService.class);
        final CompanyVacationService companyVacationService = mock(CompanyVacationService.class);
        final CompanyClosureApplicationService companyClosureApplicationService = mock(CompanyClosureApplicationService.class);
        final TurnOfTheYearAccountUpdaterConfiguration sut = new TurnOfTheYearAccountUpdaterConfiguration(properties, service, companyVacationService, companyClosureApplicationService, scheduleLocking, taskScheduler);

        final ScheduledTaskRegistrar taskRegistrar = new ScheduledTaskRegistrar();
        sut.configureTasks(taskRegistrar);

        final List<CronTask> cronTaskList = taskRegistrar.getCronTaskList();
        assertThat(cronTaskList).hasSize(2);

        final CronTask cronTask = cronTaskList.getFirst();
        assertThat(cronTask.getExpression()).isEqualTo("0 0 5 1 1 *");

        verifyNoInteractions(service);

        cronTask.getRunnable().run();
        verify(service).updateAccountsForNextPeriod();
        verify(companyVacationService).publishCompanyEvents();

        // the sync follows the account update so the new year's applications see the new accounts
        final InOrder inOrder = inOrder(service, companyVacationService, companyClosureApplicationService);
        inOrder.verify(service).updateAccountsForNextPeriod();
        inOrder.verify(companyVacationService).publishCompanyEvents();
        inOrder.verify(companyClosureApplicationService).syncAll();
    }

    @Test
    void createsMissingAccountsWithGivenCatchUpCronJobInterval() {

        when(scheduleLocking.withLock(eq("UpdateAccountsForNextPeriod"), any(Runnable.class))).thenAnswer(returnsSecondArg());
        when(scheduleLocking.withLock(eq("CreateMissingAccountsOfThisYear"), any(Runnable.class))).thenAnswer(returnsSecondArg());

        final AccountProperties properties = new AccountProperties();
        final TurnOfTheYearAccountUpdaterService service = mock(TurnOfTheYearAccountUpdaterService.class);
        final CompanyVacationService companyVacationService = mock(CompanyVacationService.class);
        final TurnOfTheYearAccountUpdaterConfiguration sut = new TurnOfTheYearAccountUpdaterConfiguration(properties, service, companyVacationService, scheduleLocking, taskScheduler);

        final ScheduledTaskRegistrar taskRegistrar = new ScheduledTaskRegistrar();
        sut.configureTasks(taskRegistrar);

        final CronTask cronTask = taskRegistrar.getCronTaskList().getLast();
        assertThat(cronTask.getExpression()).isEqualTo("0 30 5 * * *");

        cronTask.getRunnable().run();
        verify(service).createMissingAccountsOfThisYear();
        verifyNoInteractions(companyVacationService);
    }
}
