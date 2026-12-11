package org.synyx.urlaubsverwaltung.person;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.account.Account;
import org.synyx.urlaubsverwaltung.account.AccountInteractionService;
import org.synyx.urlaubsverwaltung.account.AccountService;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.ZoneOffset.UTC;
import static java.time.temporal.ChronoUnit.DAYS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.person.MailNotification.NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@SpringBootTest
@Transactional
class PersonRepositoryIT extends SingleTenantTestContainersBase {

    @Autowired
    private PersonRepository sut;

    @Autowired
    private PersonService personService;
    @Autowired
    private AccountService accountService;
    @Autowired
    private PersonActivePeriodRepository personActivePeriodRepository;
    @Autowired
    private AccountInteractionService accountInteractionService;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void countPersonByPermissionsContaining() {

        personService.create("marlene", "Marlene", "Muster", "muster@example.org", List.of(), List.of());
        personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(), List.of(USER, OFFICE));
        personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of(USER));

        final int countOfActivePersons = sut.countByPermissionsContainingAndExternalFalse(USER);
        assertThat(countOfActivePersons).isEqualTo(2);
    }

    @Test
    void ensureToFindPersonsWithRoleWithoutTheId() {

        personService.create("marlene", "Marlene", "Muster", "muster@example.org", List.of(), List.of());
        personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(), List.of(USER, OFFICE));
        personService.create("simone", "Peter", "Muster", "simone@example.org", List.of(), List.of(USER, OFFICE));
        final Person savedBettina = personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of(USER, OFFICE));

        final Long id = savedBettina.getId();
        final int countOfActivePersons = sut.countByPermissionsContainingAndIdNotIn(OFFICE, List.of(id));
        assertThat(countOfActivePersons).isEqualTo(2);
    }

    @Test
    void findByPersonByPermissionsNotContaining() {

        final Person marlene = personService.create("marlene", "Marlene", "Muster", "muster@example.org", List.of(), List.of());
        final Person peter = personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(), List.of(OFFICE));
        personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of(USER));

        final List<Person> inactivePersons = sut.findByPermissionsNotContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER);
        assertThat(inactivePersons).containsExactly(marlene, peter);
    }

    @Test
    void ensureFindByPersonByPermissionsNotContainingOrderingIsCorrect() {

        final Person xenia = personService.create("xenia", "xenia", "Basta", "xenia@example.org", List.of(), List.of());
        final Person peter = personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(), List.of());
        final Person bettina = personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of());

        final List<Person> inactivePersons = sut.findByPermissionsNotContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER);
        assertThat(inactivePersons).containsExactly(bettina, peter, xenia);
    }

    @Test
    void findByPersonByPermissionsContaining() {

        personService.create("marlene", "Marlene", "Muster", "muster@example.org", List.of(), List.of());
        final Person bettina = personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of(USER));
        final Person peter = personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(), List.of(USER, OFFICE));

        final List<Person> activePersons = sut.findByPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER);
        assertThat(activePersons).containsExactly(bettina, peter);
    }

    @Test
    void ensureFindByPersonByPermissionsContainingOrderingIsCorrect() {

        final Person xenia = personService.create("xenia", "xenia", "Basta", "xenia@example.org", List.of(), List.of(USER));
        final Person peter = personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(), List.of(USER));
        final Person bettina = personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of(USER));

        final List<Person> personsWithUserRole = sut.findByPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER);
        assertThat(personsWithUserRole).containsExactly(bettina, peter, xenia);
    }

    @Test
    void ensureFindByPersonByPermissionsContainingAndContaining() {

        personService.create("marlene", "Marlene", "Muster", "muster@example.org", List.of(), List.of(OFFICE));
        personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of(USER));
        final Person peter = personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(), List.of(USER, OFFICE));

        final List<Person> personsWithOfficeRole = sut.findByPermissionsContainingAndPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(OFFICE, USER);
        assertThat(personsWithOfficeRole).containsExactly(peter);
    }

    @Test
    void ensureFindByPersonByPermissionsContainingAndContainingOrderingIsCorrect() {

        final Person xenia = personService.create("xenia", "xenia", "Basta", "xenia@example.org", List.of(), List.of(USER, OFFICE));
        final Person peter = personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(), List.of(USER, OFFICE));
        final Person bettina = personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of(USER, OFFICE));

        final List<Person> personsWithOfficeRole = sut.findByPermissionsContainingAndPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(OFFICE, USER);
        assertThat(personsWithOfficeRole).containsExactly(bettina, peter, xenia);
    }

    @Test
    void ensureFindByPersonByPermissionsContainingAndContainingNotification() {

        personService.create("marlene", "Marlene", "Muster", "muster@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED), List.of(OFFICE));
        personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of(USER));
        final Person peter = personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED), List.of(USER, OFFICE));

        final List<Person> personsWithNotification = sut.findByPermissionsContainingAndNotificationsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER, NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED);
        assertThat(personsWithNotification).containsExactly(peter);
    }

    @Test
    void ensureFindByPersonByPermissionsContainingAndContainingNotificationsOrderingIsCorrect() {

        final Person xenia = personService.create("xenia", "xenia", "Basta", "xenia@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED), List.of(USER));
        final Person peter = personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED), List.of(USER));
        final Person bettina = personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED), List.of(USER));

        final List<Person> personsWithNotification = sut.findByPermissionsContainingAndNotificationsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER, NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED);
        assertThat(personsWithNotification).containsExactly(bettina, peter, xenia);
    }

    @Test
    void ensureFindByPermissionsNotContainingAndByNiceNameContainingIgnoreCase() {

        personService.create("username_1", "xenia", "Basta", "xenia@example.org", List.of(), List.of());
        personService.create("username_3", "Mustafa", "Tunichtgut", "mustafa@example.org", List.of(), List.of(USER));
        final Person peter = personService.create("username_2", "Peter", "Muster", "peter@example.org", List.of(), List.of());
        final Person rosamund = personService.create("username_4", "Rosamund", "Hatgoldimmund", "rosamund@example.org", List.of(), List.of(OFFICE));

        final PageRequest pageRequest = PageRequest.of(0, 10);
        final Page<Person> actual = sut.findByPermissionsNotContainingAndByNiceNameContainingIgnoreCase(USER, "mu", pageRequest);
        assertThat(actual.getContent()).containsExactly(peter, rosamund);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Peter mu", "Peter Muster"})
    void ensureFindByPermissionsNotContainingAndByNiceNameContainingIgnoreCaseWithFirstAndLastName(final String query) {
        final Person peter = personService.create("username_2", "Peter", "Muster", "peter@example.org", List.of(), List.of());
        final Page<Person> actual = sut.findByPermissionsNotContainingAndByNiceNameContainingIgnoreCase(USER, query, PageRequest.of(0, 10));
        assertThat(actual.getContent()).containsExactly(peter);
    }

    @Test
    void ensureFindByPermissionsContainingAndNiceNameContainingIgnoreCase() {
        personService.create("username_1", "xenia", "Basta", "xenia@example.org", List.of(), List.of());
        personService.create("username_2", "Peter", "Muster", "peter@example.org", List.of(), List.of());
        personService.create("username_4", "Rosamund", "Hatgoldimmund", "rosamund@example.org", List.of(), List.of());
        final Person mustafa = personService.create("username_3", "Mustafa", "Tunichtgut", "mustafa@example.org", List.of(), List.of(USER));

        final Page<Person> actual = sut.findByPermissionsContainingAndNiceNameContainingIgnoreCase(USER, "mu", PageRequest.of(0, 10));
        assertThat(actual.getContent()).containsExactly(mustafa);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Peter mu", "Peter Muster"})
    void ensureFindByPermissionsContainingAndNiceNameContainingIgnoreCaseWithFirstAndLastName(final String query) {
        final Person peter = personService.create("username_2", "Peter", "Muster", "peter@example.org", List.of(), List.of(USER));
        final Page<Person> actual = sut.findByPermissionsContainingAndNiceNameContainingIgnoreCase(USER, query, PageRequest.of(0, 10));
        assertThat(actual.getContent()).containsExactly(peter);
    }

    @Test
    void ensureFindAllByIdOrderByFirstNameAscLastNameAsc() {

        final Person person1 = personService.create("username_1", "xenia", "Basta", "xenia@example.org", List.of(), List.of(USER));
        final Person person2 = personService.create("username_2", "Peter", "Muster", "peter@example.org", List.of(), List.of(USER));
        final Person person3 = personService.create("username_3", "Mustafa", "Tunichtgut", "mustafa@example.org", List.of(), List.of());
        personService.create("username_4", "Rosamund", "Hatgoldimmund", "rosamund@example.org", List.of(), List.of(USER));

        final List<Person> actual = sut.findAllByIdIsInOrderByFirstNameAscLastNameAsc(List.of(person1.getId(), person2.getId(), person3.getId()));

        assertThat(actual).satisfiesExactly(
            person -> assertThat(person).isEqualTo(person3),
            person -> assertThat(person).isEqualTo(person2),
            person -> assertThat(person).isEqualTo(person1)
        );
    }

    @Test
    void ensurePermissionsAndNotificationsAreFetchedWithoutOneQueryPerPerson() {

        // every person gets the same permissions and notifications, so the only thing that differs between the two
        // measurements below is the number of persons - and therefore the number of collections to initialise.
        final List<Person> persons = List.of(
            personService.create("username_1", "Xenia", "Basta", "xenia@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED), List.of(USER, OFFICE)),
            personService.create("username_2", "Peter", "Muster", "peter@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED), List.of(USER, OFFICE)),
            personService.create("username_3", "Mustafa", "Tunichtgut", "mustafa@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED), List.of(USER, OFFICE))
        );

        final List<Long> personIds = persons.stream().map(Person::getId).toList();

        final long statementsForOnePerson = fetchAndTouchPermissionsAndNotifications(personIds.subList(0, 1));
        final long statementsForThreePersons = fetchAndTouchPermissionsAndNotifications(personIds);

        // fetching two more persons with their permissions and notifications must not cost any extra queries
        assertThat(statementsForThreePersons).isEqualTo(statementsForOnePerson);
    }

    @Test
    void ensureFindByUsernameIgnoreCaseCanUseAnIndex() {

        final Person person = personService.create("Marlene", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER));
        assertThat(sut.findByUsernameIgnoreCase("marlene")).contains(person);

        // a handful of rows is always cheaper to scan - forbid the scan so the planner has to use an index if one fits
        entityManager.createNativeQuery("set local enable_seqscan = off").executeUpdate();

        // the predicate hibernate renders for findByUsernameIgnoreCase
        final List<?> plan = entityManager.createNativeQuery("explain select * from person p1_0 where upper(p1_0.username)=upper('marlene')").getResultList();
        assertThat(plan).noneSatisfy(line -> assertThat(line.toString()).contains("Seq Scan"));
    }

    private long fetchAndTouchPermissionsAndNotifications(List<Long> personIds) {

        // force the next query to actually hit the database instead of returning managed entities from the session cache
        entityManager.flush();
        entityManager.clear();

        final Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        final List<Person> persons = sut.findAllByIdIsInOrderByFirstNameAscLastNameAsc(personIds);
        persons.forEach(person -> {
            person.getPermissions().size();
            person.getNotifications().size();
        });

        assertThat(persons).hasSize(personIds.size());
        return statistics.getPrepareStatementCount();
    }

    @Test
    void findAllWithAccountByYear() {

        final Year currentYear = Year.now();

        final Person person = personService.create("marlene", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER));
        personService.create("peter", "Peter", "Muster", "peter@example.org", List.of(), List.of(USER, OFFICE));
        personService.create("bettina", "bettina", "Muster", "bettina@example.org", List.of(), List.of(USER));

        final Account previousYearAccount = new Account();
        previousYearAccount.setPerson(person);
        previousYearAccount.setValidFrom(LocalDate.of(currentYear.minusYears(1).getValue(), JANUARY, 1));
        previousYearAccount.setValidTo(LocalDate.of(currentYear.minusYears(1).getValue(), DECEMBER, 31));
        accountService.save(previousYearAccount);

        final Person external = personService.create("erika", "Erika", "Extern", "erika@example.org", List.of(), List.of(USER));
        final Account externalPreviousYearAccount = new Account();
        externalPreviousYearAccount.setPerson(external);
        externalPreviousYearAccount.setValidFrom(LocalDate.of(currentYear.minusYears(1).getValue(), JANUARY, 1));
        externalPreviousYearAccount.setValidTo(LocalDate.of(currentYear.minusYears(1).getValue(), DECEMBER, 31));
        accountService.save(externalPreviousYearAccount);
        personService.update(external.getIdAsPersonId(), PersonUpdate.ofExternal(true));

        // the external person took part in absence management in the previous year only
        personActivePeriodRepository.deleteAll(personActivePeriodRepository.findAllByPersonIdOrderByValidFromAsc(external.getId()));
        final PersonActivePeriodEntity previousYearPeriod = new PersonActivePeriodEntity();
        previousYearPeriod.setPersonId(external.getId());
        previousYearPeriod.setValidFrom(yearStart(currentYear.minusYears(1)));
        previousYearPeriod.setValidTo(yearStart(currentYear.minusYears(1)).plus(30, DAYS));
        personActivePeriodRepository.save(previousYearPeriod);

        assertThat(sut.findAllWithAccountByYear(currentYear.getValue(), yearStart(currentYear), yearStart(currentYear.plusYears(1))))
            .hasSize(3)
            .doesNotContain(external);
        assertThat(sut.findAllWithAccountByYear(currentYear.minusYears(1).getValue(), yearStart(currentYear.minusYears(1)), yearStart(currentYear)))
            .containsExactlyInAnyOrder(person, external);
    }

    private static Instant yearStart(Year year) {
        return year.atDay(1).atStartOfDay(UTC).toInstant();
    }
}



