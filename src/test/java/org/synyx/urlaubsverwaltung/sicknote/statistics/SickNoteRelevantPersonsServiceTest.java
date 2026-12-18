package org.synyx.urlaubsverwaltung.sicknote.statistics;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNotePermissionEvaluator;

import java.time.LocalDate;
import java.util.List;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@ExtendWith(MockitoExtension.class)
class SickNoteRelevantPersonsServiceTest {

    private static final LocalDate FROM = LocalDate.of(2025, DECEMBER, 1);
    private static final LocalDate TO = LocalDate.of(2026, JANUARY, 31);

    private SickNoteRelevantPersonsService sut;

    @Mock
    private SickNotePermissionEvaluator sickNotePermissionEvaluator;
    @Mock
    private ReportingPersonService reportingPersonService;

    @BeforeEach
    void setUp() {
        sut = new SickNoteRelevantPersonsService(sickNotePermissionEvaluator, reportingPersonService);
    }

    @Test
    void personAllowedToViewSickNotesOfAllPersonsGetsTheSickNoteReportingPersonsOfThePeriod() {

        final Person person = person(1L, USER);
        when(sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(person)).thenReturn(true);

        final Person leftInDecember = person(2L);
        final Person joinedInJanuary = person(3L, USER);
        when(reportingPersonService.getSickNoteReportingPersons(person, new DateRange(FROM, TO))).thenReturn(List.of(leftInDecember, joinedInJanuary));

        final List<Person> actual = sut.getStatisticRelevantPersons(FROM, TO, person);

        assertThat(actual).containsExactly(leftInDecember, joinedInJanuary);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY"})
    void departmentManagementGetsTheSickNoteReportingPersonsOfThePeriod(Role role) {

        final Person departmentManagement = person(1L, USER, role, SICK_NOTE_VIEW);
        when(sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(departmentManagement)).thenReturn(false);

        final Person member = person(2L, USER);
        when(reportingPersonService.getSickNoteReportingPersons(departmentManagement, new DateRange(FROM, TO))).thenReturn(List.of(member));

        final List<Person> actual = sut.getStatisticRelevantPersons(FROM, TO, departmentManagement);

        assertThat(actual).containsExactly(member);
    }

    @Test
    void personWithSickNoteReportingGetsTheSickNoteReportingPersonsOfThePeriod() {

        final Person person = person(1L, USER, SICK_NOTE_REPORT_VIEW);

        final Person leftInDecember = person(2L);
        when(reportingPersonService.getSickNoteReportingPersons(person, new DateRange(FROM, TO))).thenReturn(List.of(leftInDecember));

        final List<Person> actual = sut.getStatisticRelevantPersons(FROM, TO, person);

        assertThat(actual).containsExactly(leftInDecember);
    }

    @Test
    void personWithSickNoteViewOnlyGetsThemself() {

        final Person person = person(1L, USER, SICK_NOTE_VIEW);
        when(sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(person)).thenReturn(false);

        final List<Person> actual = sut.getStatisticRelevantPersons(FROM, TO, person);

        assertThat(actual).containsExactly(person);
        verifyNoInteractions(reportingPersonService);
    }

    @Test
    void personWithoutAnyRelevantRoleGetsNobody() {

        final Person person = person(1L, USER);
        when(sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(person)).thenReturn(false);

        final List<Person> actual = sut.getStatisticRelevantPersons(FROM, TO, person);

        assertThat(actual).isEmpty();
        verifyNoInteractions(reportingPersonService);
    }

    private static Person person(long id, Role... roles) {
        final Person person = new Person();
        person.setId(id);
        person.setPermissions(List.of(roles));
        return person;
    }
}
