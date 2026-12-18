package org.synyx.urlaubsverwaltung.sicknote.sickdays;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonPageRequest;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedata;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedataService;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;
import org.synyx.urlaubsverwaltung.search.PageableSearchQuery;
import org.synyx.urlaubsverwaltung.settings.SettingsService;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNotePermissionEvaluator;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteService;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus;
import org.synyx.urlaubsverwaltung.sicknote.sicknotetype.SickNoteType;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTime;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeService;

import static java.time.Month.APRIL;
import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.JUNE;
import static java.time.Month.MARCH;
import static java.time.Month.MAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SECOND_STAGE_AUTHORITY;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.USER;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory.SICK_NOTE;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory.SICK_NOTE_CHILD;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.ACTIVE;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.SUBMITTED;
import static org.synyx.urlaubsverwaltung.workingtime.FederalState.GERMANY_BADEN_WUERTTEMBERG;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarFactory.workingTimeCalendarMondayToSunday;

@ExtendWith(MockitoExtension.class)
class SickDaysStatisticsServiceTest {

    private SickDaysStatisticsService sut;

    @Mock
    private SickNoteService sickNoteService;
    @Mock
    private DepartmentService departmentService;
    @Mock
    private PersonBasedataService personBasedataService;
    @Mock
    private PersonService personService;
    @Mock
    private WorkingTimeService workingTimeService;
    @Mock
    private ReportingPersonService reportingPersonService;

    @BeforeEach
    void setUp() {
        sut = new SickDaysStatisticsService(sickNoteService, departmentService, personBasedataService, personService,
            reportingPersonService, new SickNotePermissionEvaluator(departmentService, mock(SettingsService.class)), workingTimeService);
    }

    @Test
    void ensureCreatesSickNoteDetailedStatisticsAsDepartmentHeadAndSickNoteView() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person departmentHead = new Person();
        departmentHead.setPermissions(List.of(USER, DEPARTMENT_HEAD, SICK_NOTE_VIEW));
        departmentHead.setFirstName("Department");
        departmentHead.setLastName("Head");
        departmentHead.setId(42L);

        final Person member = new Person();
        member.setId(2L);
        member.setFirstName("John");
        member.setLastName("Doe");

        final SickNote sickNote = SickNote.builder()
            .person(departmentHead)
            .startDate(startDate.plusDays(5))
            .endDate(startDate.plusDays(6))
            .build();

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(departmentHead, new DateRange(startDate, endDate), personPageRequest, ""))
            .thenReturn(new PageImpl<>(List.of(departmentHead, member)));

        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(departmentHead, member), startDate, endDate)).thenReturn(List.of(sickNote));

        final PersonBasedata departmentHeadBasedata = new PersonBasedata(new PersonId(departmentHead.getId()), "Passagier1337", "additionalInfo");
        when(personBasedataService.getBasedataByPersonId(List.of(departmentHead.getId(), member.getId()))).thenReturn(Map.of(new PersonId(departmentHead.getId()), departmentHeadBasedata));

        when(departmentService.getDepartmentNamesByMembers(List.of(departmentHead, member)))
            .thenReturn(Map.of(new PersonId(departmentHead.getId()), List.of("Kitchen", "Service"), new PersonId(member.getId()), List.of("Service")));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(departmentHead, startDate, endDate, pageableSearchQuery);

        final List<SickDaysDetailedStatistics> allSicknotes = allSicknotesPage.getContent();
        assertThat(allSicknotes).hasSize(2);
        assertThat(allSicknotes.getFirst()).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEqualTo("Passagier1337");
            assertThat(actual.getPerson().getFirstName()).isEqualTo("Department");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Head");
            assertThat(actual.getDepartments()).containsExactly("Kitchen", "Service");
            assertThat(actual.getSickNotes()).containsExactly(sickNote);
        });
        assertThat(allSicknotes.get(1)).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEmpty();
            assertThat(actual.getPerson().getFirstName()).isEqualTo("John");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Doe");
            assertThat(actual.getDepartments()).containsExactly("Service");
            assertThat(actual.getSickNotes()).isEmpty();
        });
    }

    @Test
    void ensureCreatesSickNoteDetailedStatisticsAsDepartmentHeadWithoutSickNoteView() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person departmentHead = new Person();
        departmentHead.setPermissions(List.of(USER, DEPARTMENT_HEAD, SICK_NOTE_VIEW));
        departmentHead.setFirstName("Department");
        departmentHead.setLastName("Head");
        departmentHead.setId(42L);

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(departmentHead, new DateRange(startDate, endDate), personPageRequest, ""))
            .thenReturn(new PageImpl<>(List.of(departmentHead)));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(departmentHead, startDate, endDate, pageableSearchQuery);

        assertThat(allSicknotesPage.getContent()).hasSize(1);
        assertThat(allSicknotesPage.getContent().getFirst()).satisfies(statistics -> assertThat(statistics.getSickNotes()).isEmpty());
    }

    @Test
    void ensureCreatesSickNoteDetailedStatisticsAsSecondStageAuthorityAndSickNoteView() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person secondStageAuthority = new Person();
        secondStageAuthority.setId(42L);
        secondStageAuthority.setPermissions(List.of(USER, SECOND_STAGE_AUTHORITY, SICK_NOTE_VIEW));
        secondStageAuthority.setFirstName("Second");
        secondStageAuthority.setLastName("Stage");

        final Person member = new Person();
        member.setId(2L);
        member.setFirstName("John");
        member.setLastName("Doe");

        final SickNote sickNote = SickNote.builder()
            .person(secondStageAuthority)
            .startDate(startDate.plusDays(5))
            .endDate(startDate.plusDays(6))
            .build();

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(secondStageAuthority, new DateRange(startDate, endDate), personPageRequest, ""))
            .thenReturn(new PageImpl<>(List.of(member, secondStageAuthority)));

        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(member, secondStageAuthority), startDate, endDate)).thenReturn(List.of(sickNote));

        final PersonBasedata personBasedata = new PersonBasedata(new PersonId(secondStageAuthority.getId()), "Passagier1337", "additionalInfo");
        final Map<PersonId, PersonBasedata> personIdBasedatamap = Map.of(new PersonId(secondStageAuthority.getId()), personBasedata);
        when(personBasedataService.getBasedataByPersonId(List.of(member.getId(), secondStageAuthority.getId()))).thenReturn(personIdBasedatamap);

        when(departmentService.getDepartmentNamesByMembers(List.of(member, secondStageAuthority)))
            .thenReturn(Map.of(new PersonId(secondStageAuthority.getId()), List.of("Kitchen", "Service"), new PersonId(member.getId()), List.of("Service")));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(secondStageAuthority, startDate, endDate, pageableSearchQuery);

        final List<SickDaysDetailedStatistics> allSicknotes = allSicknotesPage.getContent();
        assertThat(allSicknotes).hasSize(2);
        assertThat(allSicknotes.getFirst()).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEmpty();
            assertThat(actual.getPerson().getFirstName()).isEqualTo("John");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Doe");
            assertThat(actual.getDepartments()).containsExactly("Service");
            assertThat(actual.getSickNotes()).isEmpty();
        });
        assertThat(allSicknotes.get(1)).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEqualTo("Passagier1337");
            assertThat(actual.getPerson().getFirstName()).isEqualTo("Second");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Stage");
            assertThat(actual.getDepartments()).containsExactly("Kitchen", "Service");
            assertThat(actual.getSickNotes()).containsExactly(sickNote);
        });
    }

    @Test
    void ensureCreatesSickNoteDetailedStatisticsAsSecondStageAuthorityWithoutSickNoteView() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person secondStageAuthority = new Person();
        secondStageAuthority.setPermissions(List.of(USER, SECOND_STAGE_AUTHORITY));
        secondStageAuthority.setFirstName("Second");
        secondStageAuthority.setLastName("Stage");
        secondStageAuthority.setId(42L);

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(secondStageAuthority, new DateRange(startDate, endDate), personPageRequest, ""))
            .thenReturn(new PageImpl<>(List.of(secondStageAuthority)));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(secondStageAuthority, startDate, endDate, pageableSearchQuery);

        assertThat(allSicknotesPage.getContent()).hasSize(1);
        assertThat(allSicknotesPage.getContent().getFirst()).satisfies(statistics -> assertThat(statistics.getSickNotes()).isEmpty());
    }

    @Test
    void ensureCreatesSickNoteDetailedStatisticsWithSickNoteReporting() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person reporter = new Person();
        reporter.setId(41L);
        reporter.setPermissions(List.of(USER, SICK_NOTE_REPORT_VIEW));

        final Person member = new Person();
        member.setId(42L);
        member.setPermissions(List.of(USER));
        member.setFirstName("Marlene");
        member.setLastName("Muster");

        final SickNote sickNote = SickNote.builder()
            .person(member)
            .startDate(startDate.plusDays(5))
            .endDate(startDate.plusDays(6))
            .build();

        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(member), startDate, endDate))
            .thenReturn(List.of(sickNote));

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(reporter, new DateRange(startDate, endDate), personPageRequest, "")).thenReturn(new PageImpl<>(List.of(member)));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(reporter, startDate, endDate, pageableSearchQuery);

        assertThat(allSicknotesPage.getContent()).singleElement().satisfies(actual -> {
            assertThat(actual.getPerson()).isEqualTo(member);
            assertThat(actual.getSickNotes()).containsExactly(sickNote);
        });
    }

    @Test
    void ensureCreatesSickNoteDetailedStatisticsAsOffice() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person office = new Person();
        office.setId(42L);
        office.setPermissions(List.of(USER, OFFICE));
        office.setFirstName("Office");
        office.setLastName("Person");

        final PersonBasedata personBasedata = new PersonBasedata(new PersonId(office.getId()), "Passagier1337", "additionalInfo");

        final SickNote sickNote = SickNote.builder()
            .person(office)
            .startDate(startDate.plusDays(5))
            .endDate(startDate.plusDays(6))
            .build();

        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(office), startDate, endDate))
            .thenReturn(List.of(sickNote));

        final Map<PersonId, PersonBasedata> personIdBasedatamap = Map.of(new PersonId(office.getId()), personBasedata);
        when(personBasedataService.getBasedataByPersonId(List.of(office.getId()))).thenReturn(personIdBasedatamap);

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(office, new DateRange(startDate, endDate), personPageRequest, "")).thenReturn(new PageImpl<>(List.of(office)));

        when(departmentService.getDepartmentNamesByMembers(List.of(office))).thenReturn(Map.of(new PersonId(office.getId()), List.of("Kitchen", "Service")));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(office, startDate, endDate, pageableSearchQuery);

        final List<SickDaysDetailedStatistics> allSicknotes = allSicknotesPage.getContent();
        assertThat(allSicknotes).hasSize(1);
        assertThat(allSicknotes.getFirst()).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEqualTo("Passagier1337");
            assertThat(actual.getPerson().getFirstName()).isEqualTo("Office");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Person");
            assertThat(actual.getDepartments()).containsExactly("Kitchen", "Service");
            assertThat(actual.getSickNotes()).containsExactly(sickNote);
        });
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY"})
    void ensureCreatesSickNoteDetailedStatisticsAsOfficeWithDepartmentRole(Role departmentRole) {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person office = new Person();
        office.setPermissions(List.of(USER, OFFICE, departmentRole, SICK_NOTE_VIEW));
        office.setFirstName("Office");
        office.setLastName("Person");
        office.setId(42L);

        final String personnelNumber = "Passagier1337";
        final PersonBasedata personBasedata = new PersonBasedata(new PersonId(office.getId()), personnelNumber, "additionalInfo");

        final SickNote sickNote = SickNote.builder()
            .person(office)
            .startDate(startDate.plusDays(5))
            .endDate(startDate.plusDays(6))
            .build();

        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(office), startDate, endDate))
            .thenReturn(List.of(sickNote));

        final Map<PersonId, PersonBasedata> personIdBasedatamap = Map.of(new PersonId(office.getId()), personBasedata);
        when(personBasedataService.getBasedataByPersonId(List.of(office.getId()))).thenReturn(personIdBasedatamap);

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(office, new DateRange(startDate, endDate), personPageRequest, "")).thenReturn(new PageImpl<>(List.of(office)));

        when(departmentService.getDepartmentNamesByMembers(List.of(office))).thenReturn(Map.of(new PersonId(office.getId()), List.of("Kitchen", "Service")));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(office, startDate, endDate, pageableSearchQuery);

        final List<SickDaysDetailedStatistics> allSicknotes = allSicknotesPage.getContent();
        assertThat(allSicknotes).hasSize(1);
        assertThat(allSicknotes.getFirst()).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEqualTo("Passagier1337");
            assertThat(actual.getPerson().getFirstName()).isEqualTo("Office");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Person");
            assertThat(actual.getDepartments()).containsExactly("Kitchen", "Service");
            assertThat(actual.getSickNotes()).containsExactly(sickNote);
        });
    }

    @Test
    void ensureCreatesSickNoteDetailedStatisticsAsBossAndSickNoteView() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person boss = new Person();
        boss.setId(42L);
        boss.setPermissions(List.of(USER, BOSS, SICK_NOTE_VIEW));
        boss.setFirstName("Boss");
        boss.setLastName("Person");

        final PersonBasedata personBasedata = new PersonBasedata(new PersonId(boss.getId()), "Passagier1337", "additionalInfo");

        final SickNote sickNote = SickNote.builder()
            .person(boss)
            .startDate(startDate.plusDays(5))
            .endDate(startDate.plusDays(6))
            .build();

        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(boss), startDate, endDate))
            .thenReturn(List.of(sickNote));

        final Map<PersonId, PersonBasedata> personIdBasedatamap = Map.of(new PersonId(boss.getId()), personBasedata);
        when(personBasedataService.getBasedataByPersonId(List.of(boss.getId()))).thenReturn(personIdBasedatamap);

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(boss, new DateRange(startDate, endDate), personPageRequest, "")).thenReturn(new PageImpl<>(List.of(boss)));

        when(departmentService.getDepartmentNamesByMembers(List.of(boss)))
            .thenReturn(Map.of(new PersonId(boss.getId()), List.of("Kitchen", "Service")));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(boss, startDate, endDate, pageableSearchQuery);

        final List<SickDaysDetailedStatistics> allSicknotes = allSicknotesPage.getContent();
        assertThat(allSicknotes).hasSize(1);
        assertThat(allSicknotes.getFirst()).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEqualTo("Passagier1337");
            assertThat(actual.getPerson().getFirstName()).isEqualTo("Boss");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Person");
            assertThat(actual.getDepartments()).containsExactly("Kitchen", "Service");
            assertThat(actual.getSickNotes()).containsExactly(sickNote);
        });
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY"})
    void ensureCreatesSickNoteDetailedStatisticsAsBossAndDepartmentRoleAndSickNoteView(Role departmentRole) {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person boss = new Person();
        boss.setPermissions(List.of(USER, BOSS, departmentRole, SICK_NOTE_VIEW));
        boss.setFirstName("Boss");
        boss.setLastName("Person");
        boss.setId(42L);

        final PersonBasedata personBasedata = new PersonBasedata(new PersonId(boss.getId()), "Passagier1337", "additionalInfo");

        final SickNote sickNote = SickNote.builder()
            .person(boss)
            .startDate(startDate.plusDays(5))
            .endDate(startDate.plusDays(6))
            .build();

        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(boss), startDate, endDate))
            .thenReturn(List.of(sickNote));

        final Map<PersonId, PersonBasedata> personIdBasedatamap = Map.of(new PersonId(boss.getId()), personBasedata);
        when(personBasedataService.getBasedataByPersonId(List.of(boss.getId()))).thenReturn(personIdBasedatamap);

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(boss, new DateRange(startDate, endDate), personPageRequest, "")).thenReturn(new PageImpl<>(List.of(boss)));

        when(departmentService.getDepartmentNamesByMembers(List.of(boss)))
            .thenReturn(Map.of(new PersonId(boss.getId()), List.of("Kitchen", "Service")));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(boss, startDate, endDate, pageableSearchQuery);

        final List<SickDaysDetailedStatistics> allSicknotes = allSicknotesPage.getContent();
        assertThat(allSicknotes).hasSize(1);
        assertThat(allSicknotes.getFirst()).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEqualTo("Passagier1337");
            assertThat(actual.getPerson().getFirstName()).isEqualTo("Boss");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Person");
            assertThat(actual.getDepartments()).containsExactly("Kitchen", "Service");
            assertThat(actual.getSickNotes()).containsExactly(sickNote);
        });
    }

    @Test
    void ensureCreatesSickNoteDetailedStatisticsAsBossWithoutSickNoteView() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person boss = new Person();
        boss.setPermissions(List.of(USER, BOSS));
        boss.setFirstName("Boss");
        boss.setLastName("Person");
        boss.setId(42L);

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(boss, new DateRange(startDate, endDate), personPageRequest, "")).thenReturn(new PageImpl<>(List.of(boss)));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(boss, startDate, endDate, pageableSearchQuery);

        assertThat(allSicknotesPage.getContent()).hasSize(1);
        assertThat(allSicknotesPage.getContent().getFirst()).satisfies(statistics -> assertThat(statistics.getSickNotes()).isEmpty());
    }

    @Test
    void ensureStatisticsCanBeCreatedWithPersonWithoutDepartments() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person departmentHead = new Person();
        departmentHead.setId(42L);
        departmentHead.setPermissions(List.of(USER, DEPARTMENT_HEAD, SICK_NOTE_VIEW));
        departmentHead.setFirstName("Department");
        departmentHead.setLastName("Head");

        final Person member = new Person();
        member.setId(2L);
        member.setFirstName("John");
        member.setLastName("Doe");

        final SickNote sickNote = SickNote.builder()
            .person(departmentHead)
            .startDate(startDate.plusDays(5))
            .endDate(startDate.plusDays(6))
            .build();

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(departmentHead, new DateRange(startDate, endDate), personPageRequest, ""))
            .thenReturn(new PageImpl<>(List.of(departmentHead, member)));

        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(departmentHead, member), startDate, endDate)).thenReturn(List.of(sickNote));

        final PersonBasedata departmentHeadBasedata = new PersonBasedata(new PersonId(departmentHead.getId()), "Passagier1337", "additionalInfo");
        final PersonBasedata memberBasedata = new PersonBasedata(new PersonId(2L), "000042", "additionalInfo member");
        final Map<PersonId, PersonBasedata> personIdBasedatamap = Map.of(new PersonId(departmentHead.getId()), departmentHeadBasedata, new PersonId(2L), memberBasedata);
        when(personBasedataService.getBasedataByPersonId(List.of(42L, 2L))).thenReturn(personIdBasedatamap);

        when(departmentService.getDepartmentNamesByMembers(List.of(departmentHead, member))).thenReturn(Map.of());

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(departmentHead, startDate, endDate, pageableSearchQuery);

        final List<SickDaysDetailedStatistics> allSicknotes = allSicknotesPage.getContent();
        assertThat(allSicknotes).hasSize(2);
        assertThat(allSicknotes.getFirst()).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEqualTo("Passagier1337");
            assertThat(actual.getPerson().getFirstName()).isEqualTo("Department");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Head");
            assertThat(actual.getDepartments()).isEmpty();
            assertThat(actual.getSickNotes()).containsExactly(sickNote);
        });
        assertThat(allSicknotes.get(1)).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEqualTo("000042");
            assertThat(actual.getPerson().getFirstName()).isEqualTo("John");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Doe");
            assertThat(actual.getDepartments()).isEmpty();
            assertThat(actual.getSickNotes()).isEmpty();
        });
    }

    @Test
    void ensureStatisticsCanBeCreatedWithPersonWithoutBaseData() {

        final LocalDate startDate = LocalDate.parse("2022-01-01");
        final LocalDate endDate = LocalDate.parse("2022-12-31");

        final Person departmentHead = new Person();
        departmentHead.setId(42L);
        departmentHead.setPermissions(List.of(USER, DEPARTMENT_HEAD, SICK_NOTE_VIEW));
        departmentHead.setFirstName("Department");
        departmentHead.setLastName("Head");

        final Person member = new Person();
        member.setId(2L);
        member.setFirstName("John");
        member.setLastName("Doe");

        final SickNote sickNote = SickNote.builder()
            .person(departmentHead)
            .startDate(startDate.plusDays(5))
            .endDate(startDate.plusDays(6))
            .build();

        final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
        when(reportingPersonService.getSickNoteReportingPersons(departmentHead, new DateRange(startDate, endDate), personPageRequest, ""))
            .thenReturn(new PageImpl<>(List.of(departmentHead, member)));

        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(departmentHead, member), startDate, endDate)).thenReturn(List.of(sickNote));

        final Map<PersonId, PersonBasedata> personIdBaseDataMap = Map.of();
        when(personBasedataService.getBasedataByPersonId(List.of(42L, 2L))).thenReturn(personIdBaseDataMap);

        when(departmentService.getDepartmentNamesByMembers(List.of(departmentHead, member)))
            .thenReturn(Map.of(new PersonId(42L), List.of("Kitchen", "Service"), new PersonId(2L), List.of("Service")));

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> allSicknotesPage = sut.getAll(departmentHead, startDate, endDate, pageableSearchQuery);

        final List<SickDaysDetailedStatistics> allSicknotes = allSicknotesPage.getContent();
        assertThat(allSicknotes).hasSize(2);
        assertThat(allSicknotes.getFirst()).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEmpty();
            assertThat(actual.getPerson().getFirstName()).isEqualTo("Department");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Head");
            assertThat(actual.getDepartments()).containsExactly("Kitchen", "Service");
            assertThat(actual.getSickNotes()).containsExactly(sickNote);
        });
        assertThat(allSicknotes.get(1)).satisfies(actual -> {
            assertThat(actual.getPersonalNumber()).isEmpty();
            assertThat(actual.getPerson().getFirstName()).isEqualTo("John");
            assertThat(actual.getPerson().getLastName()).isEqualTo("Doe");
            assertThat(actual.getDepartments()).containsExactly("Service");
            assertThat(actual.getSickNotes()).isEmpty();
        });
    }

    @Test
    void ensureSortsBySickDaysBeforeCuttingOutThePage() {

        final LocalDate startDate = LocalDate.of(2022, JANUARY, 1);
        final LocalDate endDate = LocalDate.of(2022, DECEMBER, 31);

        final Person office = person(42L, "Office", USER, OFFICE);
        final Person anna = person(1L, "Anna", USER);
        final Person bert = person(2L, "Bert", USER);
        final Person carl = person(3L, "Carl", USER);

        // persons come in no particular order without a person sort
        when(reportingPersonService.getSickNoteReportingPersons(office, new DateRange(startDate, endDate), PersonPageRequest.unpaged(), "")).thenReturn(new PageImpl<>(List.of(carl, office, anna, bert)));
        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(carl, office, anna, bert), startDate, endDate)).thenReturn(List.of(
            sickNote(anna, SICK_NOTE, LocalDate.of(2022, MARCH, 1), LocalDate.of(2022, MARCH, 3)),
            sickNote(bert, SICK_NOTE, LocalDate.of(2022, MARCH, 1), LocalDate.of(2022, MARCH, 1)),
            sickNote(bert, SICK_NOTE_CHILD, LocalDate.of(2022, APRIL, 1), LocalDate.of(2022, APRIL, 5)),
            sickNote(carl, SICK_NOTE, LocalDate.of(2022, MAY, 1), LocalDate.of(2022, MAY, 2))
        ));

        final PageableSearchQuery secondPage = new PageableSearchQuery(PageRequest.of(1, 2, Sort.by(Sort.Direction.DESC, "sickDays")), "");
        final Page<SickDaysDetailedStatistics> actual = sut.getAll(office, startDate, endDate, secondPage);

        // anna 3, carl 2, bert 1, office 0 - the first page holds anna and carl
        assertThat(actual.getContent()).extracting(SickDaysDetailedStatistics::getPerson).containsExactly(bert, office);
        assertThat(actual.getTotalElements()).isEqualTo(4);
    }

    @Test
    void ensureSortsByChildSickDaysAndPersonsWithTheSameDaysByName() {

        final LocalDate startDate = LocalDate.of(2022, JANUARY, 1);
        final LocalDate endDate = LocalDate.of(2022, DECEMBER, 31);

        final Person office = person(42L, "Office", USER, OFFICE);
        final Person anna = person(1L, "Anna", USER);
        final Person bert = person(2L, "Bert", USER);

        when(reportingPersonService.getSickNoteReportingPersons(office, new DateRange(startDate, endDate), PersonPageRequest.unpaged(), "")).thenReturn(new PageImpl<>(List.of(office, bert, anna)));
        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(office, bert, anna), startDate, endDate)).thenReturn(List.of(
            sickNote(anna, SICK_NOTE, LocalDate.of(2022, MARCH, 1), LocalDate.of(2022, MARCH, 10)),
            sickNote(office, SICK_NOTE_CHILD, LocalDate.of(2022, APRIL, 1), LocalDate.of(2022, APRIL, 2))
        ));

        final PageableSearchQuery firstPage = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "childSickDays")), "");
        final Page<SickDaysDetailedStatistics> actual = sut.getAll(office, startDate, endDate, firstPage);

        // the sick days of anna do not count, anna and bert have no child sick days
        assertThat(actual.getContent()).extracting(SickDaysDetailedStatistics::getPerson).containsExactly(office, anna, bert);
    }

    @Test
    void ensureBemEligibleContainsOnlyEligiblePersonsSortedByNameBeforeCuttingOutThePage() {

        final LocalDate startDate = LocalDate.of(2022, JANUARY, 1);
        final LocalDate endDate = LocalDate.of(2022, DECEMBER, 31);
        final DateRange period = new DateRange(startDate, endDate);

        final Person office = person(42L, "Office", USER, OFFICE);
        final Person anna = person(1L, "Anna", USER);
        final Person bert = person(2L, "Bert", USER);
        final Person carl = person(3L, "Carl", USER);

        when(personService.getActivePersons(PersonPageRequest.unpaged(), "")).thenReturn(new PageImpl<>(List.of(office, carl, bert, anna)));
        when(sickNoteService.getForStatesAndPerson(List.of(SUBMITTED, ACTIVE), List.of(office, carl, bert, anna), startDate, endDate)).thenReturn(List.of(
            sickNote(anna, ACTIVE, LocalDate.of(2022, MARCH, 1), LocalDate.of(2022, APRIL, 12)),
            sickNote(bert, ACTIVE, LocalDate.of(2022, MARCH, 1), LocalDate.of(2022, APRIL, 11)),
            sickNote(carl, ACTIVE, LocalDate.of(2022, MAY, 1), LocalDate.of(2022, JUNE, 19))
        ));
        when(workingTimeService.getWorkingTimesByPersonsAndDateRange(List.of(carl, bert, anna), period)).thenReturn(Map.of(
            anna, Map.of(period, workingTimeMondayToSunday(anna, startDate)),
            bert, Map.of(period, workingTimeMondayToSunday(bert, startDate)),
            carl, Map.of(period, workingTimeMondayToSunday(carl, startDate))
        ));

        final PageableSearchQuery secondPage = new PageableSearchQuery(PageRequest.of(1, 1, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> actual = sut.getAllBemEligible(office, startDate, endDate, secondPage);

        // anna 43 and carl 50 calendar days are eligible, bert 42 is not - the first page holds anna
        assertThat(actual.getContent()).extracting(SickDaysDetailedStatistics::getPerson).containsExactly(carl);
        assertThat(actual.getTotalElements()).isEqualTo(2);
        assertThat(actual.getContent().getFirst().getBemEligibility()).hasValueSatisfying(eligibility ->
            assertThat(eligibility.continuousSince()).isEqualTo(LocalDate.of(2022, JUNE, 12))
        );
    }

    @Test
    void ensureBemEligibleCountsSubmittedSickNotesButShowsTheSickDaysOfActiveOnes() {

        final LocalDate startDate = LocalDate.of(2022, JANUARY, 1);
        final LocalDate endDate = LocalDate.of(2022, DECEMBER, 31);
        final DateRange period = new DateRange(startDate, endDate);

        final Person office = person(42L, "Office", USER, OFFICE);

        final SickNote submitted = sickNote(office, SUBMITTED, LocalDate.of(2022, MARCH, 1), LocalDate.of(2022, APRIL, 12));
        final SickNote active = sickNote(office, ACTIVE, LocalDate.of(2022, MAY, 2), LocalDate.of(2022, MAY, 2));

        when(personService.getActivePersons(PersonPageRequest.unpaged(), "")).thenReturn(new PageImpl<>(List.of(office)));
        when(sickNoteService.getForStatesAndPerson(List.of(SUBMITTED, ACTIVE), List.of(office), startDate, endDate)).thenReturn(List.of(submitted, active));
        when(workingTimeService.getWorkingTimesByPersonsAndDateRange(List.of(office), period))
            .thenReturn(Map.of(office, Map.of(period, workingTimeMondayToSunday(office, startDate))));

        final PageableSearchQuery firstPage = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> actual = sut.getAllBemEligible(office, startDate, endDate, firstPage);

        assertThat(actual.getContent()).hasSize(1);
        assertThat(actual.getContent().getFirst().getBemEligibility()).isPresent();
        assertThat(actual.getContent().getFirst().getSickNotes()).containsExactly(active);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"BOSS", "DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY", "SICK_NOTE_VIEW"})
    void ensureBemEligibleIsEmptyForPersonsWithoutOfficeRole(Role role) {

        final Person person = person(42L, "Person", USER, SICK_NOTE_VIEW, role);

        final PageableSearchQuery firstPage = new PageableSearchQuery(PageRequest.of(0, 10, Sort.by("person.firstName")), "");
        final Page<SickDaysDetailedStatistics> actual = sut.getAllBemEligible(person, LocalDate.of(2022, JANUARY, 1), LocalDate.of(2022, DECEMBER, 31), firstPage);

        assertThat(actual.getContent()).isEmpty();
        verifyNoInteractions(personService, sickNoteService, workingTimeService);
    }

    private static WorkingTime workingTimeMondayToSunday(Person person, LocalDate validFrom) {
        final WorkingTime workingTime = new WorkingTime(person, validFrom, GERMANY_BADEN_WUERTTEMBERG, false);
        workingTime.setWorkingDays(List.of(DayOfWeek.values()), FULL);
        return workingTime;
    }

    private static SickNote sickNote(Person person, SickNoteStatus status, LocalDate startDate, LocalDate endDate) {
        final SickNoteType sickNoteType = new SickNoteType();
        sickNoteType.setCategory(SICK_NOTE);
        return SickNote.builder()
            .person(person)
            .sickNoteType(sickNoteType)
            .startDate(startDate)
            .endDate(endDate)
            .dayLength(FULL)
            .status(status)
            .workingTimeCalendar(workingTimeCalendarMondayToSunday(startDate, endDate))
            .build();
    }

    private static Person person(long id, String firstName, Role... roles) {
        final Person person = new Person("username" + id, "Doe", firstName, "person" + id + "@example.org");
        person.setId(id);
        person.setPermissions(List.of(roles));
        return person;
    }

    private static SickNote sickNote(Person person, SickNoteCategory category, LocalDate startDate, LocalDate endDate) {
        final SickNoteType sickNoteType = new SickNoteType();
        sickNoteType.setCategory(category);
        return SickNote.builder()
            .person(person)
            .sickNoteType(sickNoteType)
            .startDate(startDate)
            .endDate(endDate)
            .dayLength(FULL)
            .workingTimeCalendar(workingTimeCalendarMondayToSunday(startDate, endDate))
            .build();
    }
}
