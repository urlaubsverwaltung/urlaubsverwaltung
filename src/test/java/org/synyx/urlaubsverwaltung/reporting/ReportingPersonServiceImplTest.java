package org.synyx.urlaubsverwaltung.reporting;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonActivePeriod;
import org.synyx.urlaubsverwaltung.person.PersonActivePeriodService;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonPageRequest;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.PersonSortProperty;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNotePermissionEvaluator;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.person.Role.APPLICATION_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SECOND_STAGE_AUTHORITY;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@ExtendWith(MockitoExtension.class)
class ReportingPersonServiceImplTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private ReportingPersonServiceImpl sut;

    @Mock
    private PersonService personService;
    @Mock
    private DepartmentService departmentService;
    @Mock
    private PersonActivePeriodService personActivePeriodService;
    @Mock
    private SickNotePermissionEvaluator sickNotePermissionEvaluator;

    @Captor
    private ArgumentCaptor<Collection<PersonId>> personIdsCaptor;
    @Captor
    private ArgumentCaptor<Instant> fromCaptor;
    @Captor
    private ArgumentCaptor<Instant> toCaptor;

    @BeforeEach
    void setUp() {
        final Clock clock = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZONE);
        sut = new ReportingPersonServiceImpl(personService, departmentService, personActivePeriodService, sickNotePermissionEvaluator, clock);
    }

    @Test
    void officeGetsPersonWhoLeftDuringThePeriod() {

        final Person office = person(1, USER, OFFICE);
        final Person leaver = person(2);
        when(personService.getAllPersons()).thenReturn(List.of(office, leaver));
        when(personActivePeriodService.getActivePeriodsOverlapping(any(), any(), any())).thenReturn(Map.of(
            office.getIdAsPersonId(), List.of(activeSince(office, "2020-01-01T00:00:00Z")),
            leaver.getIdAsPersonId(), List.of(active(leaver, "2020-01-01T00:00:00Z", "2026-03-15T12:00:00Z"))
        ));

        final List<Person> persons = sut.getAbsenceReportingPersons(office, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactlyInAnyOrder(office, leaver);
    }

    @Test
    void officeGetsNoExternalPersonEvenForAPeriodInWhichTheyWereInternal() {

        final Person office = person(1, USER, OFFICE);
        final Person external = person(2, USER);
        external.setExternal(true);
        when(personService.getAllPersons()).thenReturn(List.of(office, external));
        givenActiveInPeriod(office);

        assertThat(sut.getAbsenceReportingPersons(office, period("2026-03-01", "2026-03-31"))).containsExactly(office);
        verify(personActivePeriodService).getActivePeriodsOverlapping(eq(List.of(office.getIdAsPersonId())), any(), any());
    }

    @Test
    void bossGetsEveryPersonActiveInThePeriod() {

        final Person boss = person(1, USER, BOSS);
        final Person other = person(2, USER);
        when(personService.getAllPersons()).thenReturn(List.of(boss, other));
        givenActiveInPeriod(boss, other);

        final List<Person> persons = sut.getAbsenceReportingPersons(boss, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactlyInAnyOrder(boss, other);
        verifyNoInteractions(departmentService);
    }

    @Test
    void personWithApplicationReportingGetsEveryPersonActiveInThePeriod() {

        final Person reporter = person(1, USER, APPLICATION_REPORT_VIEW);
        final Person leaver = person(2);
        when(personService.getAllPersons()).thenReturn(List.of(reporter, leaver));
        givenActiveInPeriod(reporter, leaver);

        final List<Person> persons = sut.getAbsenceReportingPersons(reporter, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactlyInAnyOrder(reporter, leaver);
        verifyNoInteractions(departmentService);
    }

    @Test
    void departmentHeadWithApplicationReportingGetsEveryPersonNotOnlyTheManagedMembers() {

        final Person departmentHead = person(1, USER, DEPARTMENT_HEAD, APPLICATION_REPORT_VIEW);
        final Person member = person(2, USER);
        final Person otherDepartment = person(3, USER);
        when(personService.getAllPersons()).thenReturn(List.of(departmentHead, member, otherDepartment));
        givenActiveInPeriod(departmentHead, member, otherDepartment);

        final List<Person> persons = sut.getAbsenceReportingPersons(departmentHead, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactlyInAnyOrder(departmentHead, member, otherDepartment);
        verifyNoInteractions(departmentService);
    }

    @Test
    void personWithSickNoteReportingGetsEveryPersonActiveInThePeriodForSickNotes() {

        final Person reporter = person(1, USER, SICK_NOTE_REPORT_VIEW);
        final Person leaver = person(2);
        when(personService.getAllPersons()).thenReturn(List.of(reporter, leaver));
        givenActiveInPeriod(reporter, leaver);

        final List<Person> persons = sut.getSickNoteReportingPersons(reporter, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactlyInAnyOrder(reporter, leaver);
    }

    @Test
    void departmentHeadWithSickNoteReportingGetsEveryPersonForSickNotes() {

        final Person departmentHead = person(1, USER, DEPARTMENT_HEAD, SICK_NOTE_REPORT_VIEW);
        final Person otherDepartment = person(2, USER);
        when(personService.getAllPersons()).thenReturn(List.of(departmentHead, otherDepartment));
        givenActiveInPeriod(departmentHead, otherDepartment);

        final List<Person> persons = sut.getSickNoteReportingPersons(departmentHead, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactlyInAnyOrder(departmentHead, otherDepartment);
        verifyNoInteractions(departmentService);
    }

    @Test
    void personWithApplicationReportingGetsNobodyForSickNotes() {

        final Person reporter = person(1, USER, APPLICATION_REPORT_VIEW);

        final List<Person> persons = sut.getSickNoteReportingPersons(reporter, period("2026-03-01", "2026-03-31"));

        assertThat(persons).isEmpty();
        verifyNoInteractions(personService, departmentService, personActivePeriodService);
    }

    @Test
    void personWithSickNoteReportingGetsNobodyForAbsences() {

        final Person reporter = person(1, USER, SICK_NOTE_REPORT_VIEW);

        final List<Person> persons = sut.getAbsenceReportingPersons(reporter, period("2026-03-01", "2026-03-31"));

        assertThat(persons).isEmpty();
        verifyNoInteractions(personService, departmentService, personActivePeriodService);
    }

    @Test
    void departmentHeadWithSickNoteReportingGetsOnlyTheManagedMembersForAbsences() {

        final Person departmentHead = person(1, USER, DEPARTMENT_HEAD, SICK_NOTE_REPORT_VIEW);
        final Person member = person(2, USER);
        when(departmentService.getMembersOfLedDepartments(departmentHead, Year.of(2026))).thenReturn(List.of(member));
        givenActiveInPeriod(member);

        final List<Person> persons = sut.getAbsenceReportingPersons(departmentHead, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactly(member);
        verifyNoInteractions(personService);
    }

    @Test
    void departmentHeadWithApplicationReportingGetsOnlyTheManagedMembersForSickNotes() {

        final Person departmentHead = person(1, USER, DEPARTMENT_HEAD, APPLICATION_REPORT_VIEW);
        final Person member = person(2, USER);
        when(departmentService.getMembersOfLedDepartments(departmentHead, Year.of(2026))).thenReturn(List.of(member));
        givenActiveInPeriod(member);

        final List<Person> persons = sut.getSickNoteReportingPersons(departmentHead, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactly(member);
        verifyNoInteractions(personService);
    }

    @Test
    void departmentHeadGetsManagedMembersActiveInThePeriod() {

        final Person departmentHead = person(1, USER, DEPARTMENT_HEAD);
        final Person member = person(2, USER);
        final Person joinedLater = person(3, USER);
        when(departmentService.getMembersOfLedDepartments(departmentHead, Year.of(2026))).thenReturn(List.of(member, joinedLater));
        when(personActivePeriodService.getActivePeriodsOverlapping(any(), any(), any())).thenReturn(Map.of(
            member.getIdAsPersonId(), List.of(activeSince(member, "2020-01-01T00:00:00Z")),
            joinedLater.getIdAsPersonId(), List.of()
        ));

        final List<Person> persons = sut.getAbsenceReportingPersons(departmentHead, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactly(member);
        verifyNoInteractions(personService);
    }

    @Test
    void personWithoutReportingRoleGetsNobody() {

        final Person user = person(1, USER, SICK_NOTE_VIEW);

        final List<Person> persons = sut.getAbsenceReportingPersons(user, period("2026-03-01", "2026-03-31"));

        assertThat(persons).isEmpty();
        verifyNoInteractions(personService, departmentService, personActivePeriodService);
    }

    @Test
    void officeWhoIsAlsoDepartmentHeadGetsEveryPerson() {

        final Person officeAndDepartmentHead = person(1, USER, OFFICE, DEPARTMENT_HEAD);
        final Person other = person(2, USER);
        when(personService.getAllPersons()).thenReturn(List.of(officeAndDepartmentHead, other));
        givenActiveInPeriod(officeAndDepartmentHead, other);

        final List<Person> persons = sut.getAbsenceReportingPersons(officeAndDepartmentHead, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactlyInAnyOrder(officeAndDepartmentHead, other);
        verifyNoInteractions(departmentService);
    }

    @Test
    void secondStageAuthorityGetsManagedMembersOfEveryYearOfAPeriodAcrossTheTurnOfTheYear() {

        final Person secondStageAuthority = person(1, USER, SECOND_STAGE_AUTHORITY);
        final Person leftInDecember = person(2);
        final Person joinedInJanuary = person(3, USER);
        when(departmentService.getMembersOfLedDepartments(secondStageAuthority, Year.of(2025))).thenReturn(List.of(leftInDecember));
        when(departmentService.getMembersOfLedDepartments(secondStageAuthority, Year.of(2026))).thenReturn(List.of(leftInDecember, joinedInJanuary));
        givenActiveInPeriod(leftInDecember, joinedInJanuary);

        final List<Person> persons = sut.getAbsenceReportingPersons(secondStageAuthority, period("2025-12-01", "2026-01-31"));

        assertThat(persons).containsExactly(leftInDecember, joinedInJanuary);
    }

    @Test
    void asksForActivePeriodsFromTheFirstToTheEndOfTheLastDayOfThePeriodInTheZoneOfTheClock() {

        final Person office = person(1, USER, OFFICE);
        when(personService.getAllPersons()).thenReturn(List.of(office));
        givenActiveInPeriod(office);

        sut.getAbsenceReportingPersons(office, period("2026-03-01", "2026-03-31"));

        verify(personActivePeriodService).getActivePeriodsOverlapping(personIdsCaptor.capture(), fromCaptor.capture(), toCaptor.capture());
        assertThat(personIdsCaptor.getValue()).containsExactly(office.getIdAsPersonId());
        assertThat(fromCaptor.getValue()).isEqualTo(Instant.parse("2026-02-28T23:00:00Z"));
        assertThat(toCaptor.getValue()).isEqualTo(Instant.parse("2026-03-31T22:00:00Z"));
    }

    @Test
    void personAllowedToViewSickNotesOfAllPersonsGetsEveryPersonForSickNotes() {

        final Person boss = person(1, USER, BOSS, SICK_NOTE_VIEW);
        final Person leaver = person(2);
        when(sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(boss)).thenReturn(true);
        when(personService.getAllPersons()).thenReturn(List.of(boss, leaver));
        givenActiveInPeriod(boss, leaver);

        final List<Person> persons = sut.getSickNoteReportingPersons(boss, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactlyInAnyOrder(boss, leaver);
    }

    @Test
    void bossWithoutSickNoteViewGetsNobodyForSickNotes() {

        final Person boss = person(1, USER, BOSS);
        when(sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(boss)).thenReturn(false);

        final List<Person> persons = sut.getSickNoteReportingPersons(boss, period("2026-03-01", "2026-03-31"));

        assertThat(persons).isEmpty();
        verifyNoInteractions(personService, departmentService, personActivePeriodService);
    }

    @Test
    void departmentHeadGetsManagedMembersActiveInThePeriodForSickNotes() {

        final Person departmentHead = person(1, USER, DEPARTMENT_HEAD);
        final Person member = person(2, USER);
        when(sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(departmentHead)).thenReturn(false);
        when(departmentService.getMembersOfLedDepartments(departmentHead, Year.of(2026))).thenReturn(List.of(member));
        givenActiveInPeriod(member);

        final List<Person> persons = sut.getSickNoteReportingPersons(departmentHead, period("2026-03-01", "2026-03-31"));

        assertThat(persons).containsExactly(member);
        verifyNoInteractions(personService);
    }

    @Test
    void pageOfAbsenceReportingPersonsMatchesQueryAndIsSortedAndPaged() {

        final Person office = named(1, "Anna", "Schmidt", USER, OFFICE);
        final Person carla = named(2, "Carla", "Meier", USER);
        final Person bert = named(3, "Bert", "Zander", USER);
        final Person notActiveInPeriod = named(4, "Dora", "Weber");
        when(personService.getAllPersons()).thenReturn(List.of(office, carla, bert, notActiveInPeriod));
        givenActiveInPeriod(office, carla, bert);

        final PersonPageRequest pageRequest = PersonPageRequest.of(1, 1, Sort.by(PersonSortProperty.FIRST_NAME_KEY));
        final Page<Person> page = sut.getAbsenceReportingPersons(office, period("2026-03-01", "2026-03-31"), pageRequest, "e");

        assertThat(page.getContent()).containsExactly(carla);
        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    @Test
    void personsWithTheSameFirstNameAreSortedByLastName() {

        final Person office = named(1, "Bert", "Schmidt", USER, OFFICE);
        final Person annaZeller = named(2, "Anna", "Zeller", USER);
        final Person annaAdler = named(3, "Anna", "Adler", USER);
        when(personService.getAllPersons()).thenReturn(List.of(office, annaZeller, annaAdler));
        givenActiveInPeriod(office, annaZeller, annaAdler);

        final PersonPageRequest pageRequest = PersonPageRequest.of(0, 10, Sort.by(PersonSortProperty.FIRST_NAME_KEY));
        final Page<Person> page = sut.getAbsenceReportingPersons(office, period("2026-03-01", "2026-03-31"), pageRequest, "");

        assertThat(page.getContent()).containsExactly(annaAdler, annaZeller, office);
    }

    @Test
    void pageOfSickNoteReportingPersonsMatchesQuery() {

        final Person office = named(1, "Anna", "Schmidt", USER, OFFICE);
        final Person carla = named(2, "Carla", "Meier", USER);
        when(sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(office)).thenReturn(true);
        when(personService.getAllPersons()).thenReturn(List.of(office, carla));
        givenActiveInPeriod(office, carla);

        final Page<Person> page = sut.getSickNoteReportingPersons(office, period("2026-03-01", "2026-03-31"), PersonPageRequest.unpaged(), "meier");

        assertThat(page.getContent()).containsExactly(carla);
    }

    @Test
    void queryMatchesNamesWhateverTheDefaultLocaleOfTheServer() {

        final Locale defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try {
            final Person office = named(1, "Anna", "Schmidt", USER, OFFICE);
            final Person irma = named(2, "IRMA", "Meier", USER);
            when(personService.getAllPersons()).thenReturn(List.of(office, irma));
            givenActiveInPeriod(office, irma);

            final Page<Person> page = sut.getAbsenceReportingPersons(office, period("2026-03-01", "2026-03-31"), PersonPageRequest.unpaged(), "irma");

            assertThat(page.getContent()).containsExactly(irma);
        } finally {
            Locale.setDefault(defaultLocale);
        }
    }

    @Test
    void personWithApplicationReportingMayOpenOnlyTheOverviewOfPersonsWhoseDataTheyMayAccess() {

        final Person signedInUser = person(1, USER, APPLICATION_REPORT_VIEW);
        final Person accessible = person(2, USER);
        final Person notAccessible = person(3, USER);
        when(departmentService.isSignedInUserAllowedToAccessPersonData(signedInUser, signedInUser)).thenReturn(true);
        when(departmentService.isSignedInUserAllowedToAccessPersonData(signedInUser, accessible)).thenReturn(true);
        when(departmentService.isSignedInUserAllowedToAccessPersonData(signedInUser, notAccessible)).thenReturn(false);

        final Set<Long> ids = sut.getIdsOfPersonsWithOverview(signedInUser, List.of(signedInUser, accessible, notAccessible));

        assertThat(ids).containsExactlyInAnyOrder(1L, 2L);
    }

    @Test
    void personWithSickNoteReportingMayOpenOnlyTheOverviewOfPersonsWhoseDataTheyMayAccess() {

        final Person signedInUser = person(1, USER, SICK_NOTE_REPORT_VIEW);
        final Person notAccessible = person(2, USER);
        when(departmentService.isSignedInUserAllowedToAccessPersonData(signedInUser, signedInUser)).thenReturn(true);
        when(departmentService.isSignedInUserAllowedToAccessPersonData(signedInUser, notAccessible)).thenReturn(false);

        final Set<Long> ids = sut.getIdsOfPersonsWithOverview(signedInUser, List.of(signedInUser, notAccessible));

        assertThat(ids).containsExactly(1L);
    }

    @Test
    void officeWithReportingMayOpenTheOverviewOfEveryReportingPerson() {

        final Person office = person(1, USER, OFFICE, APPLICATION_REPORT_VIEW, SICK_NOTE_REPORT_VIEW);

        final Set<Long> ids = sut.getIdsOfPersonsWithOverview(office, List.of(office, person(2, USER), person(3, USER)));

        assertThat(ids).containsExactlyInAnyOrder(1L, 2L, 3L);
        verifyNoInteractions(departmentService);
    }

    @Test
    void departmentHeadWithoutReportingMayOpenTheOverviewOfEveryReportingPerson() {

        final Person departmentHead = person(1, USER, DEPARTMENT_HEAD);

        final Set<Long> ids = sut.getIdsOfPersonsWithOverview(departmentHead, List.of(person(2, USER), person(3, USER)));

        assertThat(ids).containsExactlyInAnyOrder(2L, 3L);
        verifyNoInteractions(departmentService);
    }

    private void givenActiveInPeriod(Person... persons) {
        final Map<PersonId, List<PersonActivePeriod>> activePeriods = new HashMap<>();
        for (Person person : persons) {
            activePeriods.put(person.getIdAsPersonId(), List.of(activeSince(person, "2020-01-01T00:00:00Z")));
        }
        when(personActivePeriodService.getActivePeriodsOverlapping(any(), any(), any())).thenReturn(activePeriods);
    }

    private static DateRange period(String from, String to) {
        return new DateRange(LocalDate.parse(from), LocalDate.parse(to));
    }

    private static Person named(long id, String firstName, String lastName, Role... roles) {
        final Person person = new Person("username" + id, lastName, firstName, "person" + id + "@example.org");
        person.setId(id);
        person.setPermissions(List.of(roles));
        return person;
    }

    private static Person person(long id, Role... roles) {
        final Person person = new Person("username" + id, "Last" + id, "First" + id, "person" + id + "@example.org");
        person.setId(id);
        person.setPermissions(List.of(roles));
        return person;
    }

    private static PersonActivePeriod activeSince(Person person, String from) {
        return new PersonActivePeriod(person.getIdAsPersonId(), Instant.parse(from));
    }

    private static PersonActivePeriod active(Person person, String from, String to) {
        return new PersonActivePeriod(person.getIdAsPersonId(), Instant.parse(from), Optional.of(Instant.parse(to)));
    }
}
