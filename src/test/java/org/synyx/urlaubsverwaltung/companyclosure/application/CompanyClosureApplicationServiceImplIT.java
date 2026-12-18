package org.synyx.urlaubsverwaltung.companyclosure.application;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.account.Account;
import org.synyx.urlaubsverwaltung.account.AccountService;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationInteractionService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationStatus;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.Impact;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeWriteService;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static java.lang.invoke.MethodHandles.lookup;
import static java.math.BigDecimal.ZERO;
import static java.math.BigDecimal.valueOf;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static java.time.Month.AUGUST;
import static java.time.Month.DECEMBER;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.slf4j.LoggerFactory.getLogger;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.CANCELLED;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

/**
 * Runs the changelogs of the company vacation on PostgreSQL as well.
 */
@SpringBootTest
@Transactional
class CompanyClosureApplicationServiceImplIT extends SingleTenantTestContainersBase {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    // measured: 26 statements for a sync that changes nothing, for 10 as for 50 persons, one of them locks the closures,
    // two read the excluded persons of the closures
    private static final long MAX_STATEMENTS_OF_UNCHANGED_SYNC = 26;

    private static final CompanyClosurePeriod SUMMER = new CompanyClosurePeriod(MonthDay.of(AUGUST, 10), MonthDay.of(AUGUST, 14));
    private static final Year CURRENT_YEAR = Year.now();
    private static final LocalDate JANUARY_FIRST = CURRENT_YEAR.atDay(1);

    @Autowired
    private CompanyClosureApplicationService sut;
    @Autowired
    private CompanyClosureService companyClosureService;
    @Autowired
    private PersonService personService;
    @Autowired
    private ApplicationService applicationService;
    @Autowired
    private ApplicationInteractionService applicationInteractionService;
    @Autowired
    private CompanyClosureExceptionRepository companyClosureExceptionRepository;
    @Autowired
    private VacationTypeService vacationTypeService;
    @Autowired
    private WorkingTimeWriteService workingTimeWriteService;
    @Autowired
    private AccountService accountService;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void secondSyncChangesNothing() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        final List<Person> persons = createPersons("person", 3, List.of(USER));
        final Long closureId = createSummerClosure(office);

        sut.syncEntry(closureId, office, JANUARY_FIRST);
        final List<Application> allowedAfterFirstSync = linkedApplications(closureId, ALLOWED);

        sut.syncEntry(closureId, office, JANUARY_FIRST);

        persons.add(office);
        assertThat(allowedAfterFirstSync)
            .filteredOn(application -> persons.contains(application.getPerson()))
            .hasSize(4 * 2);
        assertThat(linkedApplications(closureId, ALLOWED)).hasSameSizeAs(allowedAfterFirstSync);
        assertThat(linkedApplications(closureId, CANCELLED)).isEmpty();
    }

    @Test
    void syncIssuesBoundedStatements() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        createPersons("first", 9, List.of(USER));
        final Long closureId = createSummerClosure(office);

        sut.syncEntry(closureId, office, JANUARY_FIRST);
        final long statementsFor10 = statementsOf(() -> sut.syncEntry(closureId, office, JANUARY_FIRST), "10 persons, unchanged");

        createPersons("second", 40, List.of(USER));
        statementsOf(() -> sut.syncEntry(closureId, office, JANUARY_FIRST), "50 persons, 40 created");
        final long statementsFor50 = statementsOf(() -> sut.syncEntry(closureId, office, JANUARY_FIRST), "50 persons, unchanged");

        assertThat(statementsFor50).isEqualTo(statementsFor10).isLessThanOrEqualTo(MAX_STATEMENTS_OF_UNCHANGED_SYNC);
    }

    @Test
    void excludedPersonGetsNoApplications() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        final List<Person> persons = createPersons("person", 2, List.of(USER));
        final Person excluded = persons.getFirst();
        final Long closureId = companyClosureService.createCompanyClosure(SUMMER, Map.of(GERMAN, "Sommerpause"), FULL,
            JANUARY_FIRST, companyVacationId(), Set.of(excluded.getIdAsPersonId()), office);

        sut.syncEntry(closureId, office, JANUARY_FIRST);

        assertThat(linkedApplications(closureId, ALLOWED))
            .extracting(Application::getPerson)
            .doesNotContain(excluded)
            .contains(persons.get(1), office);
        assertThat(sut.impact(companyClosureService.getCompanyClosureEntries().stream().filter(entry -> entry.id().equals(closureId)).findFirst().orElseThrow(), JANUARY_FIRST))
            .extracting(CompanyClosureApplicationService.Impact::person)
            .doesNotContain(excluded);
    }

    @Test
    void excludingAPersonLaterCancelsTheApplicationsFromTodayOn() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        final Person person = createPersons("person", 1, List.of(USER)).getFirst();
        final Long closureId = createSummerClosure(office);
        sut.syncEntry(closureId, office, JANUARY_FIRST);

        companyClosureService.updateCompanyClosure(closureId, Map.of(), null, null, Set.of(person.getIdAsPersonId()), office);
        sut.syncEntry(closureId, office, LocalDate.now());

        final LocalDate today = LocalDate.now();
        assertThat(linkedApplications(closureId, ALLOWED))
            .filteredOn(application -> application.getPerson().equals(person))
            .allMatch(application -> application.getEndDate().isBefore(today));
        assertThat(linkedApplications(closureId, CANCELLED))
            .filteredOn(application -> application.getPerson().equals(person))
            .isNotEmpty()
            .allMatch(application -> !application.getEndDate().isBefore(today));
    }

    @Test
    void includingAPersonAgainCreatesTheApplicationsFromTodayOn() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        final Person person = createPersons("person", 1, List.of(USER)).getFirst();
        final Long closureId = companyClosureService.createCompanyClosure(SUMMER, Map.of(GERMAN, "Sommerpause"), FULL,
            JANUARY_FIRST, companyVacationId(), Set.of(person.getIdAsPersonId()), office);
        sut.syncEntry(closureId, office, JANUARY_FIRST);

        companyClosureService.updateCompanyClosure(closureId, Map.of(), null, null, Set.of(), office);
        sut.syncEntry(closureId, office, LocalDate.now());

        final LocalDate today = LocalDate.now();
        assertThat(linkedApplications(closureId, ALLOWED))
            .filteredOn(application -> application.getPerson().equals(person))
            .isNotEmpty()
            .allMatch(application -> !application.getStartDate().isBefore(today));
    }

    @Test
    void typeRemovedFromPlannedVersionCancelsFutureApplications() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        final Long closureId = createSummerClosure(office);
        sut.syncEntry(closureId, office, JANUARY_FIRST);

        final CompanyClosureVersion withoutType = new CompanyClosureVersion(SUMMER, FULL, CURRENT_YEAR.plusYears(1).atDay(1));
        companyClosureService.updateCompanyClosure(closureId, Map.of(), withoutType, null, null, office);
        sut.syncEntry(closureId, office, JANUARY_FIRST);

        assertThat(linkedApplications(closureId, ALLOWED))
            .extracting(Application::getStartDate)
            .allMatch(start -> start.getYear() == CURRENT_YEAR.getValue())
            .isNotEmpty();
        assertThat(linkedApplications(closureId, CANCELLED))
            .extracting(Application::getStartDate)
            .allMatch(start -> start.getYear() == CURRENT_YEAR.getValue() + 1)
            .isNotEmpty();
    }

    @Test
    void officeCancellingOneApplicationOfAnOccurrenceCancelsTheOther() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        final Person anne = createPersons("anne", 1, List.of(USER)).getFirst();
        final Year nextYear = CURRENT_YEAR.plusYears(1);
        // a work day with work days before and after it splits the occurrence of next year into two applications
        final LocalDate ownDay = nextYear.atMonthDay(SUMMER.start()).datesUntil(nextYear.atMonthDay(SUMMER.end()).plusDays(1))
            .filter(date -> date.getDayOfWeek() != SATURDAY)
            .filter(date -> date.getDayOfWeek() != SUNDAY)
            .toList()
            .get(1);
        saveOwnApplication(anne, ownDay);
        final Long closureId = createSummerClosure(office);
        sut.syncEntry(closureId, office, JANUARY_FIRST);
        final List<Application> nextYearsApplications = linkedApplications(closureId, ALLOWED).stream()
            .filter(application -> application.getPerson().equals(anne))
            .filter(application -> application.getStartDate().getYear() == nextYear.getValue())
            .toList();
        assertThat(nextYearsApplications).hasSize(2);

        applicationInteractionService.cancel(nextYearsApplications.getFirst(), office, Optional.of("arbeitet durch"));

        assertThat(linkedApplications(closureId, CANCELLED))
            .extracting(Application::getId)
            .containsExactlyInAnyOrderElementsOf(nextYearsApplications.stream().map(Application::getId).toList());
        assertThat(companyClosureExceptionRepository.findAll())
            .extracting(CompanyClosureExceptionEntity::getCompanyClosureId, CompanyClosureExceptionEntity::getPersonId, CompanyClosureExceptionEntity::getOccurrenceYear)
            .containsExactly(tuple(closureId, anne.getId(), nextYear.getValue()));
    }

    @Test
    void syncEntryCarriesTheDaysLeftOverIntoTheRemainingVacationDaysOfNextYear() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        final List<Person> persons = createPersons("person", 2, List.of(USER));
        for (Person person : persons) {
            // the default account a person gets on creation is pro rata, take the whole year instead
            final Account account = accountService.getHolidaysAccount(CURRENT_YEAR.getValue(), person).orElseThrow();
            account.setAnnualVacationDays(valueOf(30));
            account.setActualVacationDays(valueOf(30));
            account.setRemainingVacationDays(ZERO);
            account.setRemainingVacationDaysNotExpiring(ZERO);
            accountService.save(account);
            final Year nextYear = CURRENT_YEAR.plusYears(1);
            accountService.save(new Account(person, nextYear.atDay(1), nextYear.atMonth(DECEMBER).atEndOfMonth(), false, null, valueOf(30), valueOf(30), ZERO, ""));
        }
        final Long closureId = createSummerClosure(office);

        sut.syncEntry(closureId, office, JANUARY_FIRST);

        final long workDaysOfSummer = SUMMER.start().atYear(CURRENT_YEAR.getValue()).datesUntil(SUMMER.end().atYear(CURRENT_YEAR.getValue()).plusDays(1))
            .filter(day -> day.getDayOfWeek() != SATURDAY && day.getDayOfWeek() != SUNDAY)
            .count();
        assertThat(accountService.getHolidaysAccount(CURRENT_YEAR.getValue() + 1, persons))
            .extracting(account -> account.getRemainingVacationDays().stripTrailingZeros())
            .containsExactly(valueOf(30 - workDaysOfSummer), valueOf(30 - workDaysOfSummer));
    }

    @Test
    void impactCountsTheDaysTheStoredClosureClosesUntilTheSaveGivesThemAType() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        final Person anne = createPersons("anne", 1, List.of(USER)).getFirst();
        final Long closureId = companyClosureService.createCompanyClosure(SUMMER, Map.of(GERMAN, "Sommerpause"), FULL, JANUARY_FIRST, null, Set.of(), office);
        final CompanyClosureEntry typed = new CompanyClosureEntry(closureId, locale -> "Sommerpause", Map.of(),
            List.of(new CompanyClosureVersion(SUMMER, FULL, JANUARY_FIRST, companyVacationId())));

        final List<Impact> impact = sut.impact(typed, JANUARY_FIRST);

        assertThat(impact)
            .filteredOn(entry -> entry.person().equals(anne))
            .extracting(Impact::year)
            .contains(CURRENT_YEAR.getValue() + 1);
    }

    private void saveOwnApplication(Person person, LocalDate day) {
        final VacationType<?> holiday = vacationTypeService.getActiveVacationTypes().stream()
            .filter(type -> type.isOfCategory(HOLIDAY))
            .findFirst()
            .orElseThrow();
        final Application application = new Application();
        application.setPerson(person);
        application.setApplier(person);
        application.setVacationType(holiday);
        application.setStartDate(day);
        application.setEndDate(day);
        application.setDayLength(FULL);
        application.setStatus(ALLOWED);
        applicationService.save(application);
    }

    private Long createSummerClosure(Person office) {
        return companyClosureService.createCompanyClosure(SUMMER, Map.of(GERMAN, "Sommerpause"), FULL, CURRENT_YEAR.atDay(1), companyVacationId(), Set.of(), office);
    }

    private Long companyVacationId() {
        return vacationTypeService.getAllVacationTypes().stream()
            .filter(VacationType::isCompanyVacation)
            .map(VacationType::getId)
            .findFirst()
            .orElseThrow();
    }

    private List<Person> createPersons(String prefix, int count, List<Role> roles) {
        final List<Person> persons = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            final Person person = personService.create(prefix + i, "Muster", "Person" + i, prefix + i + "@example.org", List.of(), roles);
            // active since 1 January, a person created today gets no applications for the days before
            workingTimeWriteService.touch(List.of(1, 2, 3, 4, 5), JANUARY_FIRST, person);
            persons.add(person);
        }
        return persons;
    }

    private List<Application> linkedApplications(Long closureId, ApplicationStatus status) {
        entityManager.flush();
        final LocalDate from = CURRENT_YEAR.atDay(1);
        final LocalDate to = CURRENT_YEAR.plusYears(1).atMonth(DECEMBER).atEndOfMonth();
        return applicationService.getForStates(List.of(status), from, to).stream()
            .filter(application -> closureId.equals(application.getCompanyClosureId()))
            .toList();
    }

    private long statementsOf(Runnable sync, String label) {
        // force queries to hit the database instead of returning managed entities from the session cache
        entityManager.flush();
        entityManager.clear();
        final Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        final long start = System.nanoTime();
        sync.run();
        entityManager.flush();
        final long statements = statistics.getPrepareStatementCount();
        LOG.info("company closure sync, {}: {} statements, {} ms", label, statements, (System.nanoTime() - start) / 1_000_000);
        return statements;
    }
}
