package org.synyx.urlaubsverwaltung.companyclosure;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.JULY;
import static java.time.Month.MAY;
import static java.util.Locale.ENGLISH;
import static java.util.Locale.GERMAN;
import static java.util.Locale.forLanguageTag;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@SpringBootTest
@Transactional
class CompanyClosureServiceImplIT extends SingleTenantTestContainersBase {

    @Autowired
    private CompanyClosureService sut;
    @Autowired
    private CompanyClosureRepository companyClosureRepository;
    @Autowired
    private CompanyClosureVersionRepository companyClosureVersionRepository;
    @Autowired
    private PersonService personService;
    @Autowired
    private VacationTypeService vacationTypeService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void defaultsExistAfterStartup() {
        assertThat(sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 1), LocalDate.of(2026, DECEMBER, 31)))
            .extracting(CompanyClosure::date, CompanyClosure::dayLength, closure -> closure.name(GERMAN), closure -> closure.name(ENGLISH))
            .containsExactly(
                tuple(LocalDate.of(2026, DECEMBER, 24), NOON, "Heiligabend", "Christmas Eve"),
                tuple(LocalDate.of(2026, DECEMBER, 31), NOON, "Silvester", "New Year's Eve"));
    }

    @Test
    void changePersistsANewVersion() {
        final Year year = Year.now();

        final Person office = personService.create("office", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER, OFFICE));

        sut.updateCompanyClosure(christmasEveId(), Map.of(), new CompanyClosureVersion(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24)), FULL, year.atDay(1)), null, office);

        final LocalDate christmasEve = year.atMonthDay(MonthDay.of(DECEMBER, 24));
        final LocalDate lastYearsChristmasEve = year.minusYears(1).atMonthDay(MonthDay.of(DECEMBER, 24));
        assertThat(sut.getCompanyClosures(christmasEve, christmasEve)).extracting(CompanyClosure::dayLength).containsExactly(FULL);
        assertThat(sut.getCompanyClosures(lastYearsChristmasEve, lastYearsChristmasEve)).extracting(CompanyClosure::dayLength).containsExactly(NOON);
        assertThat(companyClosureVersionRepository.findByLastModifiedById(office.getId()))
            .singleElement()
            .satisfies(version -> {
                assertThat(version.getValidFrom()).isEqualTo(year.atDay(1));
                assertThat(version.getLastModifiedAt()).isNotNull();
            });
    }

    @Test
    void deletingTheModifierKeepsTheVersion() {
        final Year year = Year.now();
        final Person office = personService.create("office", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER, OFFICE));
        final Person admin = personService.create("admin", "Max", "Muster", "max@example.org", List.of(), List.of(USER, OFFICE));
        sut.updateCompanyClosure(christmasEveId(), Map.of(), new CompanyClosureVersion(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24)), FULL, year.atDay(1)), null, office);

        personService.delete(office.getIdAsPersonId(), admin.getIdAsPersonId());

        final LocalDate christmasEve = year.atMonthDay(MonthDay.of(DECEMBER, 24));
        assertThat(sut.getCompanyClosures(christmasEve, christmasEve)).extracting(CompanyClosure::dayLength).containsExactly(FULL);
        assertThat(companyClosureVersionRepository.findAll())
            .filteredOn(version -> year.atDay(1).equals(version.getValidFrom()))
            .singleElement()
            .satisfies(version -> {
                assertThat(version.getLastModifiedById()).isNull();
                assertThat(version.getLastModifiedAt()).isNotNull();
            });
    }

    @Test
    void renamePersistsNamesPerLanguage() {
        final Person office = personService.create("office", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER, OFFICE));

        sut.updateCompanyClosure(christmasEveId(), Map.of(), null, Map.of(GERMAN, "Weihnachtsruhe", forLanguageTag("el"), "Χριστούγεννα"), office);

        assertThat(sut.getCompanyClosureEntries())
            .filteredOn(entry -> entry.id().equals(christmasEveId()))
            .singleElement()
            .satisfies(entry -> {
                assertThat(entry.names()).isEqualTo(Map.of(GERMAN, "Weihnachtsruhe", forLanguageTag("el"), "Χριστούγεννα"));
                assertThat(entry.name(forLanguageTag("de-AT"))).isEqualTo("Weihnachtsruhe");
                assertThat(entry.name(ENGLISH)).isEqualTo("Company closure");
            });
    }

    @Test
    void createsClosureOverNewYear() {
        final Year year = Year.now();
        final Person office = personService.create("office", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER, OFFICE));
        sut.updateCompanyClosure(newYearsEveId(), Map.of(), new CompanyClosureVersion(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31)), ZERO, year.atDay(1)), null, office);

        final CompanyClosurePeriod betweenTheYears = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(JANUARY, 6));
        sut.createCompanyClosure(betweenTheYears, Map.of(GERMAN, "Zwischen den Jahren"), FULL, year.atDay(1), null, office);

        final LocalDate from = year.atMonthDay(MonthDay.of(DECEMBER, 25));
        final LocalDate to = year.plusYears(1).atMonthDay(MonthDay.of(JANUARY, 10));
        assertThat(sut.getCompanyClosures(from, to))
            .extracting(CompanyClosure::date)
            .containsExactlyElementsOf(from.plusDays(2).datesUntil(to.minusDays(3)).toList());
    }

    @Test
    void storesVacationTypeOfVersion() {
        final Person office = personService.create("office", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER, OFFICE));
        final Long companyVacationTypeId = vacationTypeService.getAllVacationTypes().stream()
            .filter(VacationType::isCompanyVacation).findFirst().orElseThrow().getId();

        final Long id = sut.createCompanyClosure(new CompanyClosurePeriod(MonthDay.of(JULY, 1), MonthDay.of(JULY, 14)),
            Map.of(GERMAN, "Sommerpause"), FULL, Year.now().atDay(1), companyVacationTypeId, office);

        assertThat(sut.getCompanyClosureEntries())
            .filteredOn(entry -> entry.id().equals(id))
            .singleElement()
            .satisfies(entry -> assertThat(entry.vacationTypeIdOn(Year.now().atMonthDay(MonthDay.of(JULY, 2)))).contains(companyVacationTypeId));
    }

    @Test
    void rejectsClosureOverlappingAnotherOne() {
        final Year year = Year.now();
        final Person office = personService.create("office", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER, OFFICE));
        final CompanyClosurePeriod christmas = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 23), MonthDay.of(DECEMBER, 26));
        final Map<Locale, String> names = Map.of(GERMAN, "Weihnachten");
        final LocalDate validFrom = year.atDay(1);

        assertThatIllegalArgumentException().isThrownBy(() -> sut.createCompanyClosure(christmas, names, FULL, validFrom, null, office));
    }

    /**
     * Two concurrent saves of the same new closure, e.g. by a double click, both pass the overlap check.
     */
    @Test
    void rejectsSecondClosureWithSameDay() {
        companyClosureRepository.saveAndFlush(closureOn(MonthDay.of(MAY, 15)));
        final CompanyClosureEntity sameDay = closureOn(MonthDay.of(MAY, 15));

        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> companyClosureRepository.saveAndFlush(sameDay));
    }

    @Test
    void lockedClosureCannotBeLockedByAnotherTransaction() {
        final Long id = christmasEveId();

        sut.lockAndReadCompanyClosures(List.of(id));

        // the test runs in a transaction, another thread gets its own connection
        try (ExecutorService otherThread = Executors.newSingleThreadExecutor()) {
            final Future<?> lockByOtherTransaction = otherThread.submit(() ->
                jdbcTemplate.queryForList("select id from company_closure where id = ? for update nowait", Long.class, id));
            assertThatThrownBy(lockByOtherTransaction::get).hasStackTraceContaining("could not obtain lock");
        }
    }

    @Test
    void lockReadsTheClosuresAnotherTransactionChangedSinceThisOneReadThem() throws Exception {
        final Long id = christmasEveId();

        // the test runs in a transaction, another thread gets its own connection and commits
        final String setDayLength = "update company_closure_version set day_length = ? where company_closure_id = ?";
        try (ExecutorService otherThread = Executors.newSingleThreadExecutor()) {
            otherThread.submit(() -> jdbcTemplate.update(setDayLength, "FULL", id)).get();
            try {
                assertThat(sut.lockAndReadCompanyClosures(List.of(id)))
                    .flatExtracting(CompanyClosureEntry::versions)
                    .extracting(CompanyClosureVersion::dayLength)
                    .containsOnly(FULL);
            } finally {
                otherThread.submit(() -> jdbcTemplate.update(setDayLength, "NOON", id)).get();
            }
        }
    }

    private static CompanyClosureEntity closureOn(MonthDay day) {
        final CompanyClosureEntity closure = new CompanyClosureEntity();
        closure.setMonth(day.getMonthValue());
        closure.setDayOfMonth(day.getDayOfMonth());
        closure.setNameByLocale(Map.of(GERMAN, "Brückentag"));
        return closure;
    }

    private Long christmasEveId() {
        return sut.getCompanyClosureEntries().getFirst().id();
    }

    private Long newYearsEveId() {
        return sut.getCompanyClosureEntries().getLast().id();
    }
}
