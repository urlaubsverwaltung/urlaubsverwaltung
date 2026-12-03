package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.account.Account;
import org.synyx.urlaubsverwaltung.account.AccountService;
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
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteService;
import org.synyx.urlaubsverwaltung.user.UserSettingsService;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.NOVEMBER;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation.WorkingTimeCalendarEntryType.NO_WORKDAY;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation.WorkingTimeCalendarEntryType.WORKDAY;

@ExtendWith(MockitoExtension.class)
class CompanyClosureApplicationServiceImplTest {

    private static final LocalDate TODAY = LocalDate.of(2026, NOVEMBER, 6);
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
    private VacationTypeService vacationTypeService;
    @Mock
    private UserSettingsService userSettingsService;

    private VacationType<?> companyVacation;

    @BeforeEach
    void setUp() {
        final StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("company-closure.application.comment.created", GERMAN, "Angelegt aus Betriebsruhe „{0}“");
        messageSource.addMessage("company-closure.application.comment.changed", GERMAN, "Betriebsruhe geändert");
        companyVacation = ProvidedVacationType.builder(messageSource).id(42L).build();

        final Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"));
        sut = new CompanyClosureApplicationServiceImpl(companyClosureService, companyClosureExceptionRepository, personService,
            applicationService, applicationInteractionService, sickNoteService, workingTimeCalendarService, accountService,
            vacationTypeService, userSettingsService, messageSource, clock);
    }

    @Test
    void syncEntryCreatesApplicationPerActivePerson() {
        final Person office = person(10L);
        final Person anne = person(1L);
        final Person bert = person(2L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne, bert));

        sut.syncEntry(1L, office);

        final List<Application> created = createdApplications(4);
        assertThat(created)
            .extracting(Application::getPerson, Application::getStartDate, Application::getEndDate, Application::getDayLength, Application::getCompanyClosureId)
            .containsExactlyInAnyOrder(
                tuple(anne, LocalDate.of(2026, DECEMBER, 28), LocalDate.of(2027, JANUARY, 1), FULL, 1L),
                tuple(anne, LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2027, DECEMBER, 31), FULL, 1L),
                tuple(bert, LocalDate.of(2026, DECEMBER, 28), LocalDate.of(2027, JANUARY, 1), FULL, 1L),
                tuple(bert, LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2027, DECEMBER, 31), FULL, 1L));
        assertThat(created).extracting(Application::getVacationType).containsOnly(companyVacation);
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

        sut.syncEntry(1L, person(10L));

        assertThat(createdApplications(1))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactly(tuple(LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2027, DECEMBER, 31)));
    }

    @Test
    void personWithoutAccountNextYearGetsApplications() {
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31))));

        sut.syncEntry(1L, person(10L));

        assertThat(createdApplications(2))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactlyInAnyOrder(
                tuple(LocalDate.of(2026, DECEMBER, 28), LocalDate.of(2027, JANUARY, 1)),
                tuple(LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2027, DECEMBER, 31)));
    }

    @Test
    void accountEndingInTheClosureBoundsItsDays() {
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));
        when(accountService.getHolidaysAccount(2026, List.of(anne))).thenReturn(List.of(account(anne, LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 29))));
        when(accountService.getHolidaysAccount(2027, List.of(anne))).thenReturn(List.of(account(anne, LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, DECEMBER, 31))));

        sut.syncEntry(1L, person(10L));

        assertThat(createdApplications(3))
            .extracting(Application::getStartDate, Application::getEndDate)
            .containsExactlyInAnyOrder(
                tuple(LocalDate.of(2026, DECEMBER, 28), LocalDate.of(2026, DECEMBER, 29)),
                tuple(LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, JANUARY, 1)),
                tuple(LocalDate.of(2027, DECEMBER, 27), LocalDate.of(2027, DECEMBER, 31)));
    }

    @Test
    void createdApplicationCommentNamesTheClosure() {
        final Person office = person(10L);
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));

        sut.syncEntry(1L, office);

        verify(applicationInteractionService, times(2)).allowForCompanyClosure(any(Application.class), eq(office), eq("Angelegt aus Betriebsruhe „Zwischen den Jahren“"));
    }

    @Test
    void syncAllAppliesAsLastModifierOfTheVersion() {
        final Person modifier = person(10L);
        final Person anne = person(1L);
        givenClosureAndTypes();
        givenWorkingMondayToFriday(List.of(anne));
        when(companyClosureService.lastModifierOfVersionAt(eq(1L), any(LocalDate.class))).thenReturn(Optional.of(modifier));

        sut.syncAll();

        verify(applicationInteractionService, times(2)).allowForCompanyClosure(any(Application.class), eq(modifier), anyString());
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

        sut.on(new ApplicationOfCompanyClosureCancelledEvent(application));

        final ArgumentCaptor<CompanyClosureExceptionEntity> captor = ArgumentCaptor.forClass(CompanyClosureExceptionEntity.class);
        verify(companyClosureExceptionRepository).save(captor.capture());
        assertThat(captor.getValue())
            .extracting(CompanyClosureExceptionEntity::getCompanyClosureId, CompanyClosureExceptionEntity::getPersonId,
                CompanyClosureExceptionEntity::getOccurrenceYear, CompanyClosureExceptionEntity::getApplicationId)
            .containsExactly(1L, 1L, 2026, 99L);
    }

    private void givenClosureAndTypes() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(ENTRY));
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
    }

    private void givenWorkingMondayToFriday(List<Person> persons) {
        when(personService.getActivePersons()).thenReturn(persons);
        final Map<Person, WorkingTimeCalendar> calendars = new HashMap<>();
        persons.forEach(person -> calendars.put(person, mondayToFriday()));
        when(workingTimeCalendarService.getWorkingTimesByPersons(eq(persons), any(DateRange.class))).thenReturn(calendars);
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
        return person;
    }
}
