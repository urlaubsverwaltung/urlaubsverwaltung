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
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationStatus;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static java.lang.invoke.MethodHandles.lookup;
import static java.time.Month.AUGUST;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.slf4j.LoggerFactory.getLogger;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.CANCELLED;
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

    // measured: 22 statements for a sync that changes nothing, for 10 as for 50 persons
    private static final long MAX_STATEMENTS_OF_UNCHANGED_SYNC = 22;

    private static final CompanyClosurePeriod SUMMER = new CompanyClosurePeriod(MonthDay.of(AUGUST, 10), MonthDay.of(AUGUST, 14));
    private static final Year CURRENT_YEAR = Year.now();

    @Autowired
    private CompanyClosureApplicationService sut;
    @Autowired
    private CompanyClosureService companyClosureService;
    @Autowired
    private PersonService personService;
    @Autowired
    private ApplicationService applicationService;
    @Autowired
    private VacationTypeService vacationTypeService;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void secondSyncChangesNothing() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        createPersons("person", 3, List.of(USER));
        final Long closureId = createSummerClosure(office);

        sut.syncEntry(closureId, office);
        final List<Application> allowedAfterFirstSync = linkedApplications(closureId, ALLOWED);

        sut.syncEntry(closureId, office);

        assertThat(allowedAfterFirstSync).hasSize(4 * 2);
        assertThat(linkedApplications(closureId, ALLOWED)).hasSameSizeAs(allowedAfterFirstSync);
        assertThat(linkedApplications(closureId, CANCELLED)).isEmpty();
    }

    @Test
    void syncIssuesBoundedStatements() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        createPersons("first", 9, List.of(USER));
        final Long closureId = createSummerClosure(office);

        sut.syncEntry(closureId, office);
        final long statementsFor10 = statementsOf(() -> sut.syncEntry(closureId, office), "10 persons, unchanged");

        createPersons("second", 40, List.of(USER));
        statementsOf(() -> sut.syncEntry(closureId, office), "50 persons, 40 created");
        final long statementsFor50 = statementsOf(() -> sut.syncEntry(closureId, office), "50 persons, unchanged");

        assertThat(statementsFor50).isEqualTo(statementsFor10).isLessThanOrEqualTo(MAX_STATEMENTS_OF_UNCHANGED_SYNC);
    }

    @Test
    void typeRemovedFromPlannedVersionCancelsFutureApplications() {
        final Person office = createPersons("office", 1, List.of(USER, OFFICE)).getFirst();
        final Long closureId = createSummerClosure(office);
        sut.syncEntry(closureId, office);

        final CompanyClosureVersion withoutType = new CompanyClosureVersion(SUMMER, FULL, CURRENT_YEAR.plusYears(1).atDay(1));
        companyClosureService.updateCompanyClosure(closureId, Map.of(), withoutType, null, office);
        sut.syncEntry(closureId, office);

        assertThat(linkedApplications(closureId, ALLOWED))
            .extracting(Application::getStartDate)
            .allMatch(start -> start.getYear() == CURRENT_YEAR.getValue())
            .isNotEmpty();
        assertThat(linkedApplications(closureId, CANCELLED))
            .extracting(Application::getStartDate)
            .allMatch(start -> start.getYear() == CURRENT_YEAR.getValue() + 1)
            .isNotEmpty();
    }

    private Long createSummerClosure(Person office) {
        final Long companyVacationId = vacationTypeService.getAllVacationTypes().stream()
            .filter(VacationType::isCompanyVacation)
            .map(VacationType::getId)
            .findFirst()
            .orElseThrow();
        return companyClosureService.createCompanyClosure(SUMMER, Map.of(GERMAN, "Sommerpause"), FULL, CURRENT_YEAR.atDay(1), companyVacationId, office);
    }

    private List<Person> createPersons(String prefix, int count, List<Role> roles) {
        final List<Person> persons = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            persons.add(personService.create(prefix + i, "Muster", "Person" + i, prefix + i + "@example.org", List.of(), roles));
        }
        return persons;
    }

    private List<Application> linkedApplications(Long closureId, ApplicationStatus status) {
        entityManager.flush();
        final LocalDate from = CURRENT_YEAR.atDay(1);
        final LocalDate to = CURRENT_YEAR.plusYears(1).atMonth(12).atEndOfMonth();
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
