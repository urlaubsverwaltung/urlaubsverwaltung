package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import jakarta.persistence.EntityManager;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.account.Account;
import org.synyx.urlaubsverwaltung.account.AccountInteractionService;
import org.synyx.urlaubsverwaltung.account.AccountService;
import org.synyx.urlaubsverwaltung.account.HolidayAccountVacationDays;
import org.synyx.urlaubsverwaltung.account.VacationDaysLeft;
import org.synyx.urlaubsverwaltung.account.VacationDaysService;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.ExceptionLink;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.Impact;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.YearSummary;
import java.time.Year;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationInteractionService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationOfCompanyClosureCancelledEvent;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.application.vacationtype.ProvidedVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonActivePeriod;
import org.synyx.urlaubsverwaltung.person.PersonActivePeriodService;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteService;
import org.synyx.urlaubsverwaltung.user.UserSettingsService;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static java.time.Month.APRIL;
import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.JUNE;
import static java.time.Month.AUGUST;
import static java.time.Month.NOVEMBER;
import static java.time.Month.SEPTEMBER;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createSickNote;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED_CANCELLATION_REQUESTED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.CANCELLED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.TEMPORARY_ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.WAITING;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.OTHER;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;
import static org.synyx.urlaubsverwaltung.person.Role.USER;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation.WorkingTimeCalendarEntryType.NO_WORKDAY;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation.WorkingTimeCalendarEntryType.WORKDAY;

@ExtendWith(MockitoExtension.class)
class CompanyClosureApplicationServiceImplTest {

    private static final LocalDate TODAY = LocalDate.of(2026, NOVEMBER, 6);
    private static final LocalDate JANUARY_FIRST = LocalDate.of(2026, JANUARY, 1);
    private static final CompanyClosurePeriod BETWEEN_THE_YEARS = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(JANUARY, 2));
    private static final CompanyClosureEntry ENTRY = new CompanyClosureEntry(1L, locale -> "Zwischen den Jahren", Map.of(),
        List.of(new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, LocalDate.of(2026, JANUARY, 1), 42L)));

    private CompanyClosureApplicationServiceImpl sut;

    @Mock
    private CompanyClosureService companyClosureService;
    @Mock
    private CompanyClosureExceptionRepository companyClosureExceptionRepository;
    @Mock
    private PersonService personService;
    @Mock
    private PersonActivePeriodService personActivePeriodService;
    @Mock
    private ApplicationService applicationService;
    @Mock
    private ApplicationInteractionService applicationInteractionService;
    @Mock
    private SickNoteService sickNoteService;
    @Mock
    private WorkingTimeCalendarService workingTimeCalendarService;
    @Mock
    private AccountService accountService;
    @Mock
    private VacationDaysService vacationDaysService;
    @Mock
    private VacationTypeService vacationTypeService;
    @Mock
    private UserSettingsService userSettingsService;
    @Mock
    private EntityManager entityManager;
    @Mock
    private AccountInteractionService accountInteractionService;

    private VacationType<?> companyVacation;

    @BeforeEach
    void setUp() {
        final StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("company-closure.application.comment.created", GERMAN, "Angelegt aus Betriebsruhe „{0}“");
        messageSource.addMessage("company-closure.application.comment.changed", GERMAN, "Betriebsruhe geändert");
        companyVacation = ProvidedVacationType.builder(messageSource).id(42L).category(HOLIDAY).build();

        final Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"));
        sut = new CompanyClosureApplicationServiceImpl(companyClosureService, companyClosureExceptionRepository, personService,
            personActivePeriodService, applicationService, applicationInteractionService, sickNoteService, workingTimeCalendarService, accountService,
            vacationDaysService, accountInteractionService, vacationTypeService, userSettingsService, messageSource, entityManager, clock);
    }

    @Test
    void syncPersonWithoutTypedEntryDoesNothing() {
        final Person anne = person(1L);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(
            new CompanyClosureEntry(2L, locale -> "Ohne Typ", Map.of(), List.of(new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, null)))));

        sut.syncPerson(anne, JANUARY_FIRST, TODAY, TODAY);
        sut.syncAll();

        verifyNoInteractions(applicationService, applicationInteractionService, sickNoteService);
    }

    @Test
    void syncEntryCreatesApplicationPerActivePerson() {
        final Person office = person(10L);
        final Person anne = person(1L);
        final Person bert = person(2L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne, bert));

        sut.syncEntry(1L, office, JANUARY_FIRST);

        final List<Application> created = createdApplications(4);
        assertThat(created)
            .extracting(Application::getPerson, Application::getStartDate, Application::getEndDate, Application::getDayLength, Application::getCompanyClosureId)
            .containsExactlyInAnyOrder(
                tuple(anne, LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2027, JANUARY, 2), FULL, 1L),
                tuple(anne, LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2028, JANUARY, 2), FULL, 1L),
                tuple(bert, LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2027, JANUARY, 2), FULL, 1L),
                tuple(bert, LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2028, JANUARY, 2), FULL, 1L));
        assertThat(created).extracting(Application::getVacationType).containsOnly(companyVacation);
    }

    @Test
    void syncEntryUpdatesTheRemainingVacationDaysOfAllPersonsAtOnceFromTheFirstChangedYear() {
        final Person anne = person(1L);
        final Person bert = person(2L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne, bert));

        sut.syncEntry(1L, person(10L), JANUARY_FIRST);

        createdApplications(4);
        verify(accountInteractionService).updateRemainingVacationDays(2026, List.of(anne, bert));
        verifyNoMoreInteractions(accountInteractionService);
    }

    @Test
    void syncEntryLocksTheEntryBeforeReadingThePersonsAndApplications() {
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));

        sut.syncEntry(1L, person(10L), JANUARY_FIRST);

        final InOrder inOrder = inOrder(companyClosureService, personService, applicationService);
        inOrder.verify(companyClosureService).lockAndReadCompanyClosures(List.of(1L));
        inOrder.verify(personService).getActivePersons();
        inOrder.verify(applicationService).getForStatesAndPerson(any(), eq(List.of(anne)), any(), any());
    }

    @Test
    void syncAllLocksTheTypedEntriesBeforeReadingThePersons() {
        givenTypedClosureAndTypes();
        givenWorkingMondayToFriday(List.of(person(1L)));

        sut.syncAll();

        final InOrder inOrder = inOrder(companyClosureService, personService);
        inOrder.verify(companyClosureService).lockAndReadCompanyClosures(List.of(1L));
        inOrder.verify(personService).getActivePersons();
    }

    @Test
    void syncEntryClearsThePersistenceContextBeforeCreatingTheApplications() {
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));

        sut.syncEntry(1L, person(10L), JANUARY_FIRST);

        final InOrder inOrder = inOrder(entityManager, applicationInteractionService);
        inOrder.verify(entityManager).flush();
        inOrder.verify(entityManager).clear();
        inOrder.verify(applicationInteractionService, times(2)).allowForCompanyClosure(any(), any(), anyString());
    }

    @Test
    void syncPersonKeepsThePersistenceContextOfItsCaller() {
        final Person anne = person(1L);
        givenTypedClosureAndTypes();
        givenCalendars(List.of(anne), Instant.parse("2020-01-01T00:00:00Z"));

        sut.syncPerson(anne, JANUARY_FIRST, TODAY, TODAY);

        verify(applicationInteractionService, times(2)).allowForCompanyClosure(any(), any(), anyString());
        verifyNoInteractions(entityManager);
    }

    @Test
    void syncPersonLocksTheTypedEntriesBeforeReadingTheApplications() {
        final Person anne = person(1L);
        final CompanyClosureEntry untyped = new CompanyClosureEntry(2L, locale -> "Ohne Typ", Map.of(),
            List.of(new CompanyClosureVersion(new CompanyClosurePeriod(MonthDay.of(AUGUST, 10), MonthDay.of(AUGUST, 14)), FULL, null)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(untyped, ENTRY));
        when(companyClosureService.lockAndReadCompanyClosures(List.of(1L))).thenReturn(List.of(ENTRY));
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenCalendars(List.of(anne), Instant.parse("2020-01-01T00:00:00Z"));

        sut.syncPerson(anne, JANUARY_FIRST, TODAY, TODAY);

        final InOrder inOrder = inOrder(companyClosureService, applicationService);
        inOrder.verify(companyClosureService).lockAndReadCompanyClosures(List.of(1L));
        inOrder.verify(applicationService).getForStatesAndPerson(any(), eq(List.of(anne)), any(), any());
    }

    @Test
    void syncPersonPlansOnTheEntryAsReadAfterTheLock() {
        final Person anne = person(1L);
        final CompanyClosurePeriod summer = new CompanyClosurePeriod(MonthDay.of(AUGUST, 10), MonthDay.of(AUGUST, 14));
        final CompanyClosureEntry savedWhileWaiting = new CompanyClosureEntry(1L, locale -> "Sommerpause", Map.of(),
            List.of(new CompanyClosureVersion(summer, FULL, JANUARY_FIRST, 42L)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(ENTRY));
        when(companyClosureService.lockAndReadCompanyClosures(List.of(1L))).thenReturn(List.of(savedWhileWaiting));
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenCalendars(List.of(anne), Instant.parse("2020-01-01T00:00:00Z"));

        sut.syncPerson(anne, JANUARY_FIRST, TODAY, TODAY);

        assertThat(createdApplications(2))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactlyInAnyOrder(
                tuple(LocalDate.of(2026, AUGUST, 10), LocalDate.of(2026, AUGUST, 14)),
                tuple(LocalDate.of(2027, AUGUST, 10), LocalDate.of(2027, AUGUST, 14)));
    }

    @Test
    void exceptionYearIsSkipped() {
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));
        final CompanyClosureExceptionEntity exception = new CompanyClosureExceptionEntity();
        exception.setCompanyClosureId(1L);
        exception.setPersonId(1L);
        exception.setOccurrenceYear(2026);
        exception.setApplicationId(99L);
        when(companyClosureExceptionRepository.findByOccurrenceYearGreaterThanEqual(2026)).thenReturn(List.of(exception));

        sut.syncEntry(1L, person(10L), JANUARY_FIRST);

        assertThat(createdApplications(1))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactly(tuple(LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2028, JANUARY, 2)));
    }

    @Test
    void personWithoutAccountNextYearGetsApplications() {
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31))));

        sut.syncEntry(1L, person(10L), JANUARY_FIRST);

        assertThat(createdApplications(2))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactlyInAnyOrder(
                tuple(LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2027, JANUARY, 2)),
                tuple(LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2028, JANUARY, 2)));
    }

    @Test
    void accountEndingInTheClosureBoundsItsDays() {
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 29))));
        when(accountService.getHolidaysAccount(2027, List.of(anne))).thenReturn(List.of(account(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, DECEMBER, 31))));

        sut.syncEntry(1L, person(10L), JANUARY_FIRST);

        assertThat(createdApplications(3))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactlyInAnyOrder(
                tuple(LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2026, DECEMBER, 29)),
                tuple(LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, JANUARY, 2)),
                tuple(LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2028, JANUARY, 2)));
    }

    @Test
    void createdApplicationCommentNamesTheClosure() {
        final Person office = person(10L);
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));

        sut.syncEntry(1L, office, JANUARY_FIRST);

        verify(applicationInteractionService, times(2)).allowForCompanyClosure(any(Application.class), eq(office), eq("Angelegt aus Betriebsruhe „Zwischen den Jahren“"));
    }

    @Test
    void syncAllAppliesAsLastModifierOfTheVersion() {
        final Person modifier = person(10L);
        final Person anne = person(1L);
        givenTypedClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));
        when(companyClosureService.lastModifierOfVersionAt(eq(1L), any(LocalDate.class))).thenReturn(Optional.of(modifier.getIdAsPersonId()));
        when(personService.getPersonByID(10L)).thenReturn(Optional.of(modifier));

        sut.syncAll();

        verify(applicationInteractionService, times(2)).allowForCompanyClosure(any(Application.class), eq(modifier), anyString());
    }

    @Test
    void syncAllAppliesAsLastModifierOfTheVersionOfEachClosureLookingItUpOnce() {
        final Person modifierOfFirst = person(10L);
        final Person modifierOfSecond = person(11L);
        final Person anne = person(1L);
        final Person bert = person(2L);
        // equal versions of two closures, each changed by another person
        final CompanyClosureEntry second = new CompanyClosureEntry(2L, locale -> "Auch zwischen den Jahren", Map.of(), ENTRY.versions());
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(ENTRY, second));
        when(companyClosureService.lockAndReadCompanyClosures(List.of(1L, 2L))).thenReturn(List.of(ENTRY, second));
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenWorkingMondayToFriday(List.of(anne, bert));
        when(companyClosureService.lastModifierOfVersionAt(eq(1L), any(LocalDate.class))).thenReturn(Optional.of(modifierOfFirst.getIdAsPersonId()));
        when(companyClosureService.lastModifierOfVersionAt(eq(2L), any(LocalDate.class))).thenReturn(Optional.of(modifierOfSecond.getIdAsPersonId()));
        when(personService.getPersonByID(10L)).thenReturn(Optional.of(modifierOfFirst));
        when(personService.getPersonByID(11L)).thenReturn(Optional.of(modifierOfSecond));

        sut.syncAll();

        final ArgumentCaptor<Application> applicationCaptor = ArgumentCaptor.forClass(Application.class);
        final ArgumentCaptor<Person> modifierCaptor = ArgumentCaptor.forClass(Person.class);
        verify(applicationInteractionService, times(8)).allowForCompanyClosure(applicationCaptor.capture(), modifierCaptor.capture(), anyString());
        final List<Long> closureIds = applicationCaptor.getAllValues().stream().map(Application::getCompanyClosureId).toList();
        assertThat(closureIds).containsOnly(1L, 2L);
        for (int i = 0; i < closureIds.size(); i++) {
            assertThat(modifierCaptor.getAllValues().get(i)).isEqualTo(closureIds.get(i) == 1L ? modifierOfFirst : modifierOfSecond);
        }
        verify(personService).getPersonByID(10L);
        verify(personService).getPersonByID(11L);
    }

    @Test
    void listenerStoresExceptionWithOccurrenceYear() {
        final Person anne = person(1L);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(ENTRY));
        final Application application = new Application();
        application.setId(99L);
        application.setPerson(anne);
        application.setStartDate(LocalDate.of(2027, JANUARY, 2));
        application.setEndDate(LocalDate.of(2027, JANUARY, 2));
        application.setCompanyClosureId(1L);
        application.setStatus(CANCELLED);

        sut.on(new ApplicationOfCompanyClosureCancelledEvent(application));

        final ArgumentCaptor<CompanyClosureExceptionEntity> captor = ArgumentCaptor.forClass(CompanyClosureExceptionEntity.class);
        verify(companyClosureExceptionRepository).save(captor.capture());
        assertThat(captor.getValue())
            .extracting(CompanyClosureExceptionEntity::getCompanyClosureId, CompanyClosureExceptionEntity::getPersonId,
                CompanyClosureExceptionEntity::getOccurrenceYear, CompanyClosureExceptionEntity::getApplicationId)
            .containsExactly(1L, 1L, 2026, 99L);
    }

    @Test
    void listenerIgnoresACancellationRequest() {
        final Application application = new Application();
        application.setCompanyClosureId(1L);
        application.setStatus(ALLOWED_CANCELLATION_REQUESTED);

        sut.on(new ApplicationOfCompanyClosureCancelledEvent(application));

        verifyNoInteractions(companyClosureExceptionRepository, companyClosureService);
    }

    @Test
    void syncPersonDoesNothingForAnInactivePerson() {
        final Person inactive = person(1L);
        inactive.setPermissions(List.of());

        sut.syncPerson(inactive, JANUARY_FIRST, TODAY, TODAY);

        verifyNoInteractions(companyClosureService, applicationService, applicationInteractionService);
    }

    @Test
    void personGetsNothingBeforeTheirActivePeriod() {
        final CompanyClosurePeriod summer = new CompanyClosurePeriod(MonthDay.of(AUGUST, 10), MonthDay.of(AUGUST, 14));
        final CompanyClosureEntry summerBreak = new CompanyClosureEntry(1L, locale -> "Sommerpause", Map.of(),
            List.of(new CompanyClosureVersion(summer, FULL, JANUARY_FIRST, 42L)));
        when(companyClosureService.lockAndReadCompanyClosures(List.of(1L))).thenReturn(List.of(summerBreak));
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        final Person anne = person(1L);
        givenWorkingMondayToFriday(List.of(anne), LocalDate.of(2026, SEPTEMBER, 1).atStartOfDay(ZoneId.of("UTC")).toInstant());

        sut.syncEntry(1L, person(10L), JANUARY_FIRST);

        assertThat(createdApplications(1))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactly(tuple(LocalDate.of(2027, AUGUST, 10), LocalDate.of(2027, AUGUST, 14)));
    }

    @Test
    void typeOfAnotherCategoryCreatesNothingAndCancelsTheFutureApplication() {
        final StaticMessageSource messageSource = new StaticMessageSource();
        final VacationType<?> special = ProvidedVacationType.builder(messageSource).id(42L).category(OTHER).build();
        when(companyClosureService.lockAndReadCompanyClosures(List.of(1L))).thenReturn(List.of(ENTRY));
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(special));
        final Person anne = person(1L);
        givenWorkingMondayToFriday(List.of(anne));
        final Application future = new Application();
        future.setId(5L);
        future.setPerson(anne);
        future.setStartDate(LocalDate.of(2026, DECEMBER, 28));
        future.setEndDate(LocalDate.of(2027, JANUARY, 1));
        future.setDayLength(FULL);
        future.setVacationType(special);
        future.setStatus(ALLOWED);
        future.setCompanyClosureId(1L);
        when(applicationService.getForStatesAndPerson(any(), eq(List.of(anne)), any(), any())).thenReturn(List.of(future));
        final Person office = person(10L);

        sut.syncEntry(1L, office, JANUARY_FIRST);

        verify(applicationInteractionService).cancelForCompanyClosure(future, office, "Betriebsruhe geändert");
        verify(applicationInteractionService, never()).allowForCompanyClosure(any(), any(), any());
        // the cancelled days count as left again, so they carry over into the remaining days of the following years
        verify(accountInteractionService).updateRemainingVacationDays(2026, List.of(anne));
    }

    @Test
    void sickNoteEnteredAfterNewYearCancelsTheApplicationOfTheLastOccurrence() {
        final Person anne = person(1L);
        final Application application = linkedApplicationOfLastOccurrence(anne);
        givenSickAfterNewYear(anne, application, LocalDate.of(2026, DECEMBER, 28));

        syncAfterNewYear().syncPerson(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2026, DECEMBER, 28), LocalDate.of(2027, JANUARY, 2));

        verify(applicationInteractionService).cancelForCompanyClosure(application, anne, "Betriebsruhe geändert");
        // the occurrences of 2027 and 2028 are created as usual
        assertThat(createdApplications(2))
            .extracting(Application::getStartDate)
            .noneMatch(start -> start.isBefore(LocalDate.of(2027, DECEMBER, 1)));
        // from the year of the cancelled application, the earliest one changed
        verify(accountInteractionService).updateRemainingVacationDays(2026, List.of(anne));
    }

    @Test
    void sickNoteEnteredAfterNewYearShrinksTheApplicationOfTheLastOccurrence() {
        final Person anne = person(1L);
        final Application application = linkedApplicationOfLastOccurrence(anne);
        givenSickAfterNewYear(anne, application, LocalDate.of(2026, DECEMBER, 29));

        syncAfterNewYear().syncPerson(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2026, DECEMBER, 29), LocalDate.of(2027, JANUARY, 2));

        verify(applicationInteractionService).cancelForCompanyClosure(application, anne, "Betriebsruhe geändert");
        assertThat(createdApplications(3))
            .filteredOn(created -> created.getStartDate().isBefore(LocalDate.of(2027, DECEMBER, 1)))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactly(tuple(LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2026, DECEMBER, 28)));
    }

    @Test
    void sickNoteOfAnEarlierYearLeavesTheOccurrencesItDoesNotOverlap() {
        final Person anne = person(1L);
        // the calendar starts in 2026: planned again, the application of 2025 would lose its days and be cancelled
        final Application ofOccurrence2025 = linkedApplication(anne, LocalDate.of(2025, DECEMBER, 29));
        ofOccurrence2025.setId(6L);
        ofOccurrence2025.setEndDate(LocalDate.of(2026, JANUARY, 2));
        ofOccurrence2025.setDayLength(FULL);
        ofOccurrence2025.setStatus(ALLOWED);
        ofOccurrence2025.setVacationType(companyVacation);
        final Application ofOccurrence2026 = linkedApplicationOfLastOccurrence(anne);
        ofOccurrence2026.setVacationType(companyVacation);
        givenTypedClosureAndTypes();
        givenCalendars(List.of(anne), Instant.parse("2020-01-01T00:00:00Z"));
        when(applicationService.getForStatesAndPerson(any(), eq(List.of(anne)), any(), any())).thenReturn(List.of(ofOccurrence2025, ofOccurrence2026));
        when(sickNoteService.getForStatesAndPerson(any(), eq(List.of(anne)), any(), any()))
            .thenReturn(List.of(createSickNote(anne, LocalDate.of(2025, JUNE, 2), LocalDate.of(2025, JUNE, 4), FULL)));

        syncAfterNewYear().syncPerson(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2025, JUNE, 2), LocalDate.of(2025, JUNE, 4));

        verify(applicationInteractionService, never()).cancelForCompanyClosure(any(), any(), any());
        assertThat(createdApplications(2))
            .extracting(Application::getStartDate)
            .noneMatch(start -> start.isBefore(LocalDate.of(2027, DECEMBER, 1)));
    }

    @Test
    void sickNoteInTheNewYearPartShrinksTheApplicationOfTheLastOccurrence() {
        final Person anne = person(1L);
        final Application application = linkedApplicationOfLastOccurrence(anne);
        givenSickAfterNewYear(anne, application, LocalDate.of(2027, JANUARY, 1));

        syncAfterNewYear().syncPerson(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, JANUARY, 2));

        verify(applicationInteractionService).cancelForCompanyClosure(application, anne, "Betriebsruhe geändert");
        assertThat(createdApplications(3))
            .filteredOn(created -> created.getStartDate().isBefore(LocalDate.of(2027, DECEMBER, 1)))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactly(tuple(LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2026, DECEMBER, 31)));
    }

    @Test
    void syncOnADayOfTheNewYearPartKeepsTheUnchangedApplicationOfTheLastOccurrence() {
        final Person anne = person(1L);
        final Application application = linkedApplicationOfLastOccurrence(anne);
        application.setVacationType(companyVacation);
        givenTypedClosureAndTypes();
        givenCalendars(List.of(anne), Instant.parse("2020-01-01T00:00:00Z"));
        when(applicationService.getForStatesAndPerson(any(), eq(List.of(anne)), any(), any())).thenReturn(List.of(application));

        syncAfterNewYear().syncPerson(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, JANUARY, 1));

        verify(applicationInteractionService, never()).cancelForCompanyClosure(any(), any(), any());
        assertThat(createdApplications(2))
            .extracting(Application::getStartDate)
            .noneMatch(start -> start.isBefore(LocalDate.of(2027, DECEMBER, 1)));
    }

    @Test
    void sickNoteBeforeNewYearShrinksTheNewYearPartOfAVersionFromNewYear() {
        final Person anne = person(1L);
        // until 2026 the closure is in August, from 2027 between the years: 30. and 31.12.2026 are not closed
        final CompanyClosureEntry movedToNewYear = new CompanyClosureEntry(1L, locale -> "Zwischen den Jahren", Map.of(), List.of(
            new CompanyClosureVersion(new CompanyClosurePeriod(MonthDay.of(AUGUST, 3), MonthDay.of(AUGUST, 14)), FULL, LocalDate.of(2026, JANUARY, 1), 42L),
            new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, LocalDate.of(2027, JANUARY, 1), 42L)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(movedToNewYear));
        when(companyClosureService.lockAndReadCompanyClosures(List.of(1L))).thenReturn(List.of(movedToNewYear));
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenCalendars(List.of(anne), Instant.parse("2020-01-01T00:00:00Z"));
        final Application newYearPart = linkedApplication(anne, LocalDate.of(2027, JANUARY, 1));
        newYearPart.setId(5L);
        newYearPart.setDayLength(FULL);
        newYearPart.setStatus(ALLOWED);
        newYearPart.setVacationType(companyVacation);
        when(applicationService.getForStatesAndPerson(any(), eq(List.of(anne)), any(), any())).thenReturn(List.of(newYearPart));
        when(sickNoteService.getForStatesAndPerson(any(), eq(List.of(anne)), any(), any()))
            .thenReturn(List.of(createSickNote(anne, LocalDate.of(2026, DECEMBER, 30), LocalDate.of(2027, JANUARY, 2), FULL)));

        syncAfterNewYear().syncPerson(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2026, DECEMBER, 30), LocalDate.of(2027, JANUARY, 2));

        verify(applicationInteractionService).cancelForCompanyClosure(newYearPart, anne, "Betriebsruhe geändert");
    }

    private static Application linkedApplicationOfLastOccurrence(Person person) {
        final Application application = linkedApplication(person, LocalDate.of(2026, DECEMBER, 27));
        application.setId(5L);
        application.setEndDate(LocalDate.of(2027, JANUARY, 2));
        application.setDayLength(FULL);
        application.setStatus(ALLOWED);
        return application;
    }

    /**
     * The sick note until 02.01.2027 is entered on 05.01.2027.
     */
    private void givenSickAfterNewYear(Person person, Application application, LocalDate sickFrom) {
        application.setVacationType(companyVacation);
        givenTypedClosureAndTypes();
        givenCalendars(List.of(person), Instant.parse("2020-01-01T00:00:00Z"));
        when(applicationService.getForStatesAndPerson(any(), eq(List.of(person)), any(), any())).thenReturn(List.of(application));
        when(sickNoteService.getForStatesAndPerson(any(), eq(List.of(person)), any(), any()))
            .thenReturn(List.of(createSickNote(person, sickFrom, LocalDate.of(2027, JANUARY, 2), FULL)));
    }

    private CompanyClosureApplicationServiceImpl syncAfterNewYear() {
        final StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("company-closure.application.comment.created", GERMAN, "Angelegt aus Betriebsruhe „{0}“");
        messageSource.addMessage("company-closure.application.comment.changed", GERMAN, "Betriebsruhe geändert");
        final Clock clock = Clock.fixed(LocalDate.of(2027, JANUARY, 5).atStartOfDay(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"));
        return new CompanyClosureApplicationServiceImpl(companyClosureService, companyClosureExceptionRepository, personService,
            personActivePeriodService, applicationService, applicationInteractionService, sickNoteService, workingTimeCalendarService, accountService,
            vacationDaysService, accountInteractionService, vacationTypeService, userSettingsService, messageSource, entityManager, clock);
    }

    @Test
    void summaryCountsPersonsAndListsExceptions() {
        final Person anne = person(1L);
        final Person bob = person(2L);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(ENTRY));
        // ENTRY crosses the new year: 1.1.2026 belongs to the occurrence of 2025, 1.1.2027 to the one of 2026
        when(applicationService.getForCompanyClosure(1L, List.of(WAITING, TEMPORARY_ALLOWED, ALLOWED, ALLOWED_CANCELLATION_REQUESTED), JANUARY_FIRST))
            .thenReturn(List.of(
                linkedApplication(anne, LocalDate.of(2025, DECEMBER, 28)),
                linkedApplication(anne, LocalDate.of(2026, JANUARY, 1)),
                linkedApplication(anne, LocalDate.of(2026, DECEMBER, 28)),
                linkedApplication(anne, LocalDate.of(2027, JANUARY, 1)),
                linkedApplication(bob, LocalDate.of(2027, DECEMBER, 27))));
        final CompanyClosureExceptionEntity exception = new CompanyClosureExceptionEntity();
        exception.setPersonId(2L);
        exception.setOccurrenceYear(2026);
        exception.setApplicationId(7L);
        when(companyClosureExceptionRepository.findByCompanyClosureIdAndOccurrenceYearGreaterThanEqual(1L, 2026)).thenReturn(List.of(exception));
        when(personService.getAllPersonsByIds(List.of(new PersonId(2L)))).thenReturn(List.of(bob));

        assertThat(sut.summaries(1L)).containsExactly(
            new YearSummary(2026, 1, List.of(new ExceptionLink(bob.getNiceName(), 7L))),
            new YearSummary(2027, 1, List.of()));
    }

    @Test
    void summaryOmitsYearsWithoutApplicationsAndExceptions() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(ENTRY));

        assertThat(sut.summaries(1L)).isEmpty();
        verifyNoInteractions(personService);
    }

    private static Application linkedApplication(Person person, LocalDate start) {
        final Application application = new Application();
        application.setPerson(person);
        application.setStartDate(start);
        application.setEndDate(start);
        application.setCompanyClosureId(1L);
        return application;
    }

    @Test
    void impactListsAvailableAndNeededDaysPerYear() {
        final Person anne = person(1L);
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenWorkingMondayToFriday(List.of(anne));
        final Account account2026 = account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31));
        final Account account2027 = account(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, DECEMBER, 31));
        account2026.setExpiryDateLocally(LocalDate.of(2026, APRIL, 1));
        account2027.setExpiryDateLocally(LocalDate.of(2027, APRIL, 1));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account2026));
        when(accountService.getHolidaysAccount(2027, List.of(anne))).thenReturn(List.of(account2027));
        when(vacationDaysService.getVacationDaysLeft(List.of(account2026), Year.of(2026), List.of(account2027)))
            .thenReturn(Map.of(account2026, left(account2026, 3)));
        when(vacationDaysService.getVacationDaysLeft(List.of(account2027), Year.of(2027), List.of()))
            .thenReturn(Map.of(account2027, left(account2027, 10)));

        final List<Impact> impact = sut.impact(ENTRY, JANUARY_FIRST);

        assertThat(impact).containsExactly(
            new Impact(anne, 2026, BigDecimal.valueOf(3), BigDecimal.valueOf(4), false),
            new Impact(anne, 2027, BigDecimal.valueOf(10), BigDecimal.valueOf(6), false));
        assertThat(impact).extracting(Impact::daysLeftAfter, Impact::isShort)
            .containsExactly(tuple(BigDecimal.valueOf(-1), true), tuple(BigDecimal.valueOf(4), false));
    }

    @Test
    void impactOfAYearWithoutAccountProjectsTheAccountOfThePreviousYear() {
        final Person anne = person(1L);
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenWorkingMondayToFriday(List.of(anne));
        final Account account2026 = account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31));
        account2026.setExpiryDateLocally(LocalDate.of(2026, APRIL, 1));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account2026));
        when(vacationDaysService.getVacationDaysLeft(List.of(account2026), Year.of(2026), List.of()))
            .thenReturn(Map.of(account2026, left(account2026, 13)));

        final List<Impact> impact = sut.impact(ENTRY, JANUARY_FIRST);

        // annual 10 of 2026 plus the 13 - 4 days left at the end of 2026
        assertThat(impact).containsExactly(
            new Impact(anne, 2026, BigDecimal.valueOf(13), BigDecimal.valueOf(4), false),
            new Impact(anne, 2027, BigDecimal.valueOf(19), BigDecimal.valueOf(6), true));
    }

    @Test
    void impactOfAYearWithoutAccountCarriesOverWhatThePreviousYearOverdraws() {
        final Person anne = person(1L);
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenWorkingMondayToFriday(List.of(anne));
        final Account account2026 = account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31));
        account2026.setExpiryDateLocally(LocalDate.of(2026, APRIL, 1));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account2026));
        when(vacationDaysService.getVacationDaysLeft(List.of(account2026), Year.of(2026), List.of()))
            .thenReturn(Map.of(account2026, left(account2026, 3)));

        final List<Impact> impact = sut.impact(ENTRY, JANUARY_FIRST);

        // annual 10 of 2026 and the 3 - 4 days 2026 overdraws
        assertThat(impact).extracting(Impact::year, Impact::availableDays, Impact::projected)
            .containsExactly(tuple(2026, BigDecimal.valueOf(3), false), tuple(2027, BigDecimal.valueOf(9), true));
    }

    @Test
    void impactOfAYearWithoutAccountDropsTheCarriedOverDaysThatExpireBeforeTheClosure() {
        final Person anne = person(1L);
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenWorkingMondayToFriday(List.of(anne));
        final Account account2026 = account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31));
        account2026.setExpiryDateLocally(LocalDate.of(2026, APRIL, 1));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account2026));
        when(vacationDaysService.getVacationDaysLeft(List.of(account2026), Year.of(2026), List.of()))
            .thenReturn(Map.of(account2026, left(account2026, 13)));
        final CompanyClosurePeriod summer = new CompanyClosurePeriod(MonthDay.of(AUGUST, 3), MonthDay.of(AUGUST, 7));
        final CompanyClosureEntry summerEntry = new CompanyClosureEntry(1L, locale -> "Sommer", Map.of(),
            List.of(new CompanyClosureVersion(summer, FULL, LocalDate.of(2026, JANUARY, 1), 42L)));

        final List<Impact> impact = sut.impact(summerEntry, JANUARY_FIRST);

        // the 13 days left at the end of 2026 expire on April 1st 2027, before the closure in August
        assertThat(impact).extracting(Impact::year, Impact::availableDays, Impact::projected)
            .contains(tuple(2027, BigDecimal.TEN, true));
    }

    @Test
    void impactOfAYearWithoutAccountKeepsTheOverdrawnDaysAfterTheExpiryDate() {
        final Person anne = person(1L);
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenWorkingMondayToFriday(List.of(anne));
        final Account account2026 = account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31));
        account2026.setExpiryDateLocally(LocalDate.of(2026, APRIL, 1));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account2026));
        when(vacationDaysService.getVacationDaysLeft(List.of(account2026), Year.of(2026), List.of()))
            .thenReturn(Map.of(account2026, left(account2026, 3)));
        final CompanyClosurePeriod summer = new CompanyClosurePeriod(MonthDay.of(AUGUST, 3), MonthDay.of(AUGUST, 7));
        final CompanyClosureEntry summerEntry = new CompanyClosureEntry(1L, locale -> "Sommer", Map.of(),
            List.of(new CompanyClosureVersion(summer, FULL, LocalDate.of(2026, JANUARY, 1), 42L)));

        final List<Impact> impact = sut.impact(summerEntry, JANUARY_FIRST);

        // the 3 - 5 days 2026 overdraws do not expire, they reduce the annual 10 days of 2027 like a negative remaining
        assertThat(impact).extracting(Impact::year, Impact::availableDays, Impact::projected)
            .contains(tuple(2027, BigDecimal.valueOf(8), true));
    }

    @Test
    void impactWithoutAccountCountsZeroAvailable() {
        final Person anne = person(1L);
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenWorkingMondayToFriday(List.of(anne));

        final List<Impact> impact = sut.impact(ENTRY, JANUARY_FIRST);

        assertThat(impact).extracting(Impact::year, Impact::availableDays, Impact::projected)
            .containsExactly(tuple(2026, BigDecimal.ZERO, false), tuple(2027, BigDecimal.ZERO, false));
    }

    @Test
    void impactOfAClosureWithoutTypeIsEmpty() {
        final CompanyClosureEntry untyped = new CompanyClosureEntry(null, locale -> "", Map.of(), List.of(new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, null)));

        assertThat(sut.impact(untyped, JANUARY_FIRST)).isEmpty();
        verifyNoInteractions(applicationService);
    }

    @Test
    void cancelledApplicationsAreCreditedBack() {
        final Person anne = person(1L);
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenWorkingMondayToFriday(List.of(anne));
        final Account account2026 = account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31));
        final Account account2027 = account(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, DECEMBER, 31));
        account2026.setExpiryDateLocally(LocalDate.of(2026, APRIL, 1));
        account2027.setExpiryDateLocally(LocalDate.of(2027, APRIL, 1));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account2026));
        when(accountService.getHolidaysAccount(2027, List.of(anne))).thenReturn(List.of(account2027));
        when(vacationDaysService.getVacationDaysLeft(List.of(account2026), Year.of(2026), List.of(account2027)))
            .thenReturn(Map.of(account2026, left(account2026, 1)));
        when(vacationDaysService.getVacationDaysLeft(List.of(account2027), Year.of(2027), List.of()))
            .thenReturn(Map.of(account2027, left(account2027, 10)));
        final Application existing = new Application();
        existing.setId(5L);
        existing.setPerson(anne);
        existing.setStartDate(LocalDate.of(2026, DECEMBER, 28));
        existing.setEndDate(LocalDate.of(2026, DECEMBER, 30));
        existing.setDayLength(FULL);
        existing.setVacationType(companyVacation);
        existing.setStatus(ALLOWED);
        existing.setCompanyClosureId(1L);
        when(applicationService.getForStatesAndPerson(any(), eq(List.of(anne)), any(), any())).thenReturn(List.of(existing));

        assertThat(sut.impact(ENTRY, JANUARY_FIRST)).extracting(Impact::year, Impact::availableDays)
            .containsExactly(tuple(2026, BigDecimal.valueOf(1 + 3)), tuple(2027, BigDecimal.valueOf(10)));
    }

    @Test
    void runOverNewYearCountsDaysPerYear() {
        final Person anne = person(1L);
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        givenWorkingMondayToFriday(List.of(anne));

        assertThat(sut.impact(ENTRY, JANUARY_FIRST)).extracting(Impact::year, Impact::neededDays)
            .containsExactly(tuple(2026, BigDecimal.valueOf(4)), tuple(2027, BigDecimal.valueOf(1 + 5)));
    }

    private static HolidayAccountVacationDays left(Account account, int days) {
        final VacationDaysLeft left = VacationDaysLeft.builder().withAnnualVacation(BigDecimal.valueOf(days)).build();
        return new HolidayAccountVacationDays(account, left, left);
    }

    private void givenClosureAndTypes() {
        when(companyClosureService.lockAndReadCompanyClosures(List.of(1L))).thenReturn(List.of(ENTRY));
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
    }

    /**
     * For a sync of all typed entries, which tells them from all entries before it locks them.
     */
    private void givenTypedClosureAndTypes() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(ENTRY));
        givenClosureAndTypes();
    }

    private void givenWorkingMondayToFriday(List<Person> persons) {
        givenWorkingMondayToFriday(persons, Instant.parse("2020-01-01T00:00:00Z"));
    }

    private void givenWorkingMondayToFriday(List<Person> persons, Instant activeFrom) {
        when(personService.getActivePersons()).thenReturn(persons);
        givenCalendars(persons, activeFrom);
    }

    private void givenCalendars(List<Person> persons, Instant activeFrom) {
        final Map<Person, WorkingTimeCalendar> calendars = new HashMap<>();
        persons.forEach(person -> calendars.put(person, mondayToFriday()));
        when(workingTimeCalendarService.getWorkingTimesByPersons(eq(persons), any(DateRange.class))).thenReturn(calendars);
        final Map<PersonId, List<PersonActivePeriod>> activePeriods = new HashMap<>();
        persons.forEach(person -> activePeriods.put(person.getIdAsPersonId(), List.of(new PersonActivePeriod(person.getIdAsPersonId(), activeFrom))));
        when(personActivePeriodService.getActivePeriodsOverlapping(anyCollection(), any(Instant.class), any(Instant.class))).thenReturn(activePeriods);
    }

    private List<Application> createdApplications(int count) {
        final ArgumentCaptor<Application> captor = ArgumentCaptor.forClass(Application.class);
        verify(applicationInteractionService, times(count)).allowForCompanyClosure(captor.capture(), any(Person.class), anyString());
        return captor.getAllValues();
    }

    private static WorkingTimeCalendar mondayToFriday() {
        final Map<LocalDate, WorkingDayInformation> workingDays = new HashMap<>();
        LocalDate.of(2026, JANUARY, 1).datesUntil(LocalDate.of(2029, JANUARY, 1))
            .forEach(date -> workingDays.put(date, workingDay(date)));
        return new WorkingTimeCalendar(workingDays);
    }

    private static WorkingDayInformation workingDay(LocalDate date) {
        final boolean weekend = date.getDayOfWeek() == SATURDAY || date.getDayOfWeek() == SUNDAY;
        return weekend ? new WorkingDayInformation(ZERO, NO_WORKDAY, NO_WORKDAY) : new WorkingDayInformation(FULL, WORKDAY, WORKDAY);
    }

    private static Account account(Person person, LocalDate validFrom, LocalDate validTo) {
        return new Account(person, validFrom, validTo, true, null, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, "");
    }

    private static Person person(Long id) {
        final Person person = new Person("user" + id, "Muster", "Marlene", "user" + id + "@example.org");
        person.setId(id);
        person.setPermissions(List.of(USER));
        return person;
    }
}
