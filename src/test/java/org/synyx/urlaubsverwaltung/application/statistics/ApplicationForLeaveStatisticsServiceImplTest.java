package org.synyx.urlaubsverwaltung.application.statistics;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationStatus;
import org.synyx.urlaubsverwaltung.application.vacationtype.ProvidedVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonPageRequest;
import org.synyx.urlaubsverwaltung.person.PersonSortProperty;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedata;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedataService;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;
import org.synyx.urlaubsverwaltung.web.FilterPeriod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@ExtendWith(MockitoExtension.class)
class ApplicationForLeaveStatisticsServiceImplTest {

    private ApplicationForLeaveStatisticsServiceImpl sut;

    @Mock
    private ReportingPersonService reportingPersonService;
    @Mock
    private PersonBasedataService personBasedataService;
    @Mock
    private ApplicationService applicationService;
    @Mock
    private ApplicationForLeaveStatisticsBuilder applicationForLeaveStatisticsBuilder;
    @Mock
    private VacationTypeService vacationTypeService;

    @BeforeEach
    void setUp() {
        sut = new ApplicationForLeaveStatisticsServiceImpl(reportingPersonService, personBasedataService, applicationService,
            applicationForLeaveStatisticsBuilder, vacationTypeService);
    }

    @Nested
    class GetStatisticsSortedByPerson {

        @ParameterizedTest
        @EnumSource(value = Role.class, names = {"BOSS", "OFFICE", "APPLICATION_REPORT_VIEW"})
        void ensureUsingAllActivePersonsForRequestingUserWithRole(Role role) {

            final LocalDate startDate = LocalDate.parse("2018-01-01");
            final LocalDate endDate = LocalDate.parse("2018-12-31");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person personRequestingStatistics = new Person();
            personRequestingStatistics.setId(1L);
            personRequestingStatistics.setPermissions(List.of(USER, role));

            final Person person = new Person();
            person.setId(2L);
            person.setPermissions(List.of(USER));

            final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
            when(reportingPersonService.getAbsenceReportingPersons(personRequestingStatistics, new DateRange(startDate, endDate), personPageRequest, "")).thenReturn(new PageImpl<>(List.of(person)));

            final VacationType<?> vacationType = ProvidedVacationType.builder(new StaticMessageSource()).build();
            final List<VacationType<?>> activeVacationTypes = List.of(vacationType);
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(activeVacationTypes);

            when(applicationForLeaveStatisticsBuilder.build(List.of(person), startDate, endDate, activeVacationTypes))
                .thenReturn(Map.of(
                    person, Optional.of(new ApplicationForLeaveStatistics(person, activeVacationTypes)))
                );

            final Page<ApplicationForLeaveStatistics> actual =
                sut.getStatisticsSortedByPerson(personRequestingStatistics, filterPeriod, personPageRequest, "");

            assertThat(actual.getContent()).hasSize(1);
            assertThat(actual.getContent().getFirst().getPerson()).isEqualTo(person);
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = {"DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY"})
        void ensureUsingManagedMembersOfRequestingUserWithRole(Role role) {

            final LocalDate startDate = LocalDate.parse("2018-01-01");
            final LocalDate endDate = LocalDate.parse("2018-12-31");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person personRequestingStatistics = new Person();
            personRequestingStatistics.setId(1L);
            personRequestingStatistics.setPermissions(List.of(USER, role));

            final Person member = new Person();
            member.setId(2L);
            member.setPermissions(List.of(USER));

            final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
            when(reportingPersonService.getAbsenceReportingPersons(personRequestingStatistics, new DateRange(startDate, endDate), personPageRequest, ""))
                .thenReturn(new PageImpl<>(List.of(member)));

            final VacationType<?> vacationType = ProvidedVacationType.builder(new StaticMessageSource()).build();
            final List<VacationType<?>> vacationTypes = List.of(vacationType);
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(vacationTypes);

            when(applicationForLeaveStatisticsBuilder.build(List.of(member), startDate, endDate, vacationTypes))
                .thenReturn(Map.of(
                    member, Optional.of(new ApplicationForLeaveStatistics(member, vacationTypes)))
                );

            final Page<ApplicationForLeaveStatistics> actual =
                sut.getStatisticsSortedByPerson(personRequestingStatistics, filterPeriod, personPageRequest, "");

            assertThat(actual.getContent()).hasSize(1);
            assertThat(actual.getContent().getFirst().getPerson()).isEqualTo(member);
        }

        @Test
        void ensureStatisticsAreSortedByPerson() {
            final LocalDate startDate = LocalDate.parse("2018-01-01");
            final LocalDate endDate = LocalDate.parse("2018-12-31");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person officePerson = new Person();
            officePerson.setId(1L);
            officePerson.setPermissions(List.of(USER, OFFICE));

            final Person anne = new Person();
            anne.setId(2L);
            anne.setPermissions(List.of(USER));
            anne.setFirstName("Anne");

            final Person anja = new Person();
            anja.setId(3L);
            anja.setPermissions(List.of(USER));
            anja.setFirstName("Anja");

            final Person brunhilde = new Person();
            brunhilde.setId(4L);
            brunhilde.setPermissions(List.of(USER));
            brunhilde.setFirstName("Brunhilde");

            final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
            when(reportingPersonService.getAbsenceReportingPersons(officePerson, new DateRange(startDate, endDate), personPageRequest, ""))
                // return sorted list (sorted based on pageRequest)
                .thenReturn(new PageImpl<>(List.of(anja, anne, brunhilde)));

            final VacationType<?> vacationType = ProvidedVacationType.builder(new StaticMessageSource()).build();
            final List<VacationType<?>> activeVacationTypes = List.of(vacationType);
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(activeVacationTypes);

            when(applicationForLeaveStatisticsBuilder.build(List.of(anja, anne, brunhilde), startDate, endDate, activeVacationTypes))
                .thenReturn(Map.of(
                    anne, Optional.of(new ApplicationForLeaveStatistics(anne, activeVacationTypes)),
                    brunhilde, Optional.of(new ApplicationForLeaveStatistics(brunhilde, activeVacationTypes)),
                    anja, Optional.of(new ApplicationForLeaveStatistics(anja, activeVacationTypes))
                ));

            final Page<ApplicationForLeaveStatistics> actual =
                sut.getStatisticsSortedByPerson(officePerson, filterPeriod, personPageRequest, "");

            final List<ApplicationForLeaveStatistics> actualStatistics = actual.getContent();
            assertThat(actualStatistics).hasSize(3);
            assertThat(actualStatistics.getFirst().getPerson()).isEqualTo(anja);
            assertThat(actualStatistics.get(1).getPerson()).isEqualTo(anne);
            assertThat(actualStatistics.get(2).getPerson()).isEqualTo(brunhilde);
        }

        @Test
        void ensureStatisticsRequestedForBasicUserHimself() {

            final LocalDate startDate = LocalDate.parse("2018-01-01");
            final LocalDate endDate = LocalDate.parse("2018-12-31");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person user = new Person();
            user.setId(1L);
            user.setPermissions(List.of(USER));

            final VacationType<?> vacationType = ProvidedVacationType.builder(new StaticMessageSource()).build();
            final List<VacationType<?>> vacationTypes = List.of(vacationType);
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(vacationTypes);

            when(applicationForLeaveStatisticsBuilder.build(List.of(user), startDate, endDate, vacationTypes))
                .thenReturn(Map.of(user, Optional.of(new ApplicationForLeaveStatistics(user, vacationTypes))));

            final PersonPageRequest pageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
            final Page<ApplicationForLeaveStatistics> statisticsPage = sut.getStatisticsSortedByPerson(user, filterPeriod, pageRequest, "");
            assertThat(statisticsPage.getContent()).hasSize(1);
            assertThat(statisticsPage.getContent().getFirst().getPerson()).isEqualTo(user);
        }

        @Test
        void getStatisticsForOfficeWithPersonWithPersonBasedata() {

            final LocalDate startDate = LocalDate.parse("2018-01-01");
            final LocalDate endDate = LocalDate.parse("2018-12-31");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person office = new Person();
            office.setId(1L);
            office.setPermissions(List.of(USER, OFFICE));

            final Person person = new Person();
            person.setId(2L);
            person.setPermissions(List.of(USER));

            final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by("firstName"));
            when(reportingPersonService.getAbsenceReportingPersons(office, new DateRange(startDate, endDate), personPageRequest, "")).thenReturn(new PageImpl<>(List.of(person)));

            final PersonBasedata personBasedata = new PersonBasedata(new PersonId(2L), "42", "additional information");
            when(personBasedataService.getBasedataByPersonId(List.of(2L))).thenReturn(Map.of(new PersonId(2L), personBasedata));

            final VacationType<?> vacationType = ProvidedVacationType.builder(new StaticMessageSource()).build();
            final List<VacationType<?>> vacationTypes = List.of(vacationType);
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(vacationTypes);

            final ApplicationForLeaveStatistics applicationForLeaveStatistics = new ApplicationForLeaveStatistics(person, vacationTypes);
            when(applicationForLeaveStatisticsBuilder.build(List.of(person), startDate, endDate, vacationTypes))
                .thenReturn(Map.of(person, Optional.of(applicationForLeaveStatistics)));

            final Page<ApplicationForLeaveStatistics> statisticsPage = sut.getStatisticsSortedByPerson(office, filterPeriod, personPageRequest, "");
            assertThat(statisticsPage.getContent()).hasSize(1);

            final ApplicationForLeaveStatistics applicationForLeaveStatisticsOfPerson = statisticsPage.getContent().getFirst();
            assertThat(applicationForLeaveStatisticsOfPerson.getPerson()).isEqualTo(person);
            assertThat(applicationForLeaveStatisticsOfPerson.getPersonBasedata()).hasValue(personBasedata);
        }

        @Test
        void getStatisticsSortedByPersonForOfficeWithPersonWithPersonBasedata() {

            final LocalDate startDate = LocalDate.parse("2018-01-01");
            final LocalDate endDate = LocalDate.parse("2018-12-31");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person office = new Person();
            office.setId(1L);
            office.setPermissions(List.of(USER, OFFICE));

            final Person person = new Person();
            person.setId(2L);
            person.setPermissions(List.of(USER));

            final PersonPageRequest personPageRequest = PersonPageRequest.of(0, 10, Sort.by(PersonSortProperty.FIRST_NAME_KEY));
            when(reportingPersonService.getAbsenceReportingPersons(office, new DateRange(startDate, endDate), personPageRequest, "")).thenReturn(new PageImpl<>(List.of(person)));

            final PersonBasedata personBasedata = new PersonBasedata(new PersonId(2L), "42", "additional information");
            when(personBasedataService.getBasedataByPersonId(List.of(2L))).thenReturn(Map.of(new PersonId(2L), personBasedata));

            final VacationType<?> vacationType = ProvidedVacationType.builder(new StaticMessageSource()).build();
            final List<VacationType<?>> vacationTypes = List.of(vacationType);
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(vacationTypes);

            final ApplicationForLeaveStatistics applicationForLeaveStatistics = new ApplicationForLeaveStatistics(person, vacationTypes);
            when(applicationForLeaveStatisticsBuilder.build(List.of(person), startDate, endDate, vacationTypes))
                .thenReturn(Map.of(person, Optional.of(applicationForLeaveStatistics)));

            final Page<ApplicationForLeaveStatistics> statisticsPage = sut.getStatisticsSortedByPerson(office, filterPeriod, personPageRequest, "");
            assertThat(statisticsPage.getContent()).hasSize(1);

            final ApplicationForLeaveStatistics applicationForLeaveStatisticsOfPerson = statisticsPage.getContent().getFirst();
            assertThat(applicationForLeaveStatisticsOfPerson.getPerson()).isEqualTo(person);
            assertThat(applicationForLeaveStatisticsOfPerson.getPersonBasedata()).hasValue(personBasedata);
        }
    }

    @Nested
    class GetStatisticsSortedByStatistics {

        /**
         * The builder registers an entry for every person it is asked about, but the page must not depend on it: a
         * person missing from the map is one person without statistics, not a broken page for the whole company.
         */
        @Test
        void ensurePersonsMissingFromTheBuiltStatisticsAreSkippedInsteadOfFailing() {

            final LocalDate startDate = LocalDate.parse("2018-01-01");
            final LocalDate endDate = LocalDate.parse("2018-12-31");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person office = new Person();
            office.setId(1L);
            office.setPermissions(List.of(USER, OFFICE));

            final Person withoutStatistics = new Person();
            withoutStatistics.setId(2L);
            withoutStatistics.setPermissions(List.of(USER));

            final List<Person> persons = List.of(office, withoutStatistics);
            when(reportingPersonService.getAbsenceReportingPersons(eq(office), eq(new DateRange(startDate, endDate)), any(PersonPageRequest.PersonPageRequestUnpaged.class), eq("")))
                .thenReturn(new PageImpl<>(persons));

            final List<VacationType<?>> vacationTypes = List.of(ProvidedVacationType.builder(new StaticMessageSource()).build());
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(vacationTypes);

            final List<Application> applications = List.of();
            when(applicationService.getApplicationsForACertainPeriodAndStatus(startDate, endDate, ApplicationStatus.activeStatuses(), ""))
                .thenReturn(applications);

            // the second person is missing from the map entirely
            when(applicationForLeaveStatisticsBuilder.build(persons, startDate, endDate, vacationTypes, applications))
                .thenReturn(Map.of(office, Optional.of(new ApplicationForLeaveStatistics(office, vacationTypes))));

            final ApplicationForLeaveStatisticsPageRequest pageRequest = ApplicationForLeaveStatisticsPageRequest.of(0, 10, Sort.by("leftVacationDaysForYear"));
            final Page<ApplicationForLeaveStatistics> actual = sut.getStatisticsSortedByStatistics(office, filterPeriod, pageRequest, "");

            assertThat(actual.getContent()).hasSize(1);
            assertThat(actual.getContent().getFirst().getPerson()).isEqualTo(office);
        }

        /**
         * The left overtime <em>of the year</em> is derived from the applications handed to the builder, so fetching
         * only the requested period would understate it for everyone who reduced overtime outside that period.
         */
        @Test
        void ensureApplicationsOfTheWholeYearAreFetchedEvenForAShorterPeriod() {

            final LocalDate startDate = LocalDate.parse("2018-06-01");
            final LocalDate endDate = LocalDate.parse("2018-06-30");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person office = new Person();
            office.setId(1L);
            office.setPermissions(List.of(USER, OFFICE));

            when(reportingPersonService.getAbsenceReportingPersons(eq(office), eq(new DateRange(startDate, endDate)), any(PersonPageRequest.PersonPageRequestUnpaged.class), eq("")))
                .thenReturn(new PageImpl<>(List.of(office)));

            final List<VacationType<?>> vacationTypes = List.of(ProvidedVacationType.builder(new StaticMessageSource()).build());
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(vacationTypes);

            final List<Application> applications = List.of(new Application());
            when(applicationService.getApplicationsForACertainPeriodAndStatus(
                LocalDate.parse("2018-01-01"), LocalDate.parse("2018-12-31"), ApplicationStatus.activeStatuses(), ""))
                .thenReturn(applications);

            when(applicationForLeaveStatisticsBuilder.build(List.of(office), startDate, endDate, vacationTypes, applications))
                .thenReturn(Map.of(office, Optional.of(new ApplicationForLeaveStatistics(office, vacationTypes))));

            final ApplicationForLeaveStatisticsPageRequest pageRequest = ApplicationForLeaveStatisticsPageRequest.of(0, 10, Sort.by("leftVacationDaysForYear"));
            sut.getStatisticsSortedByStatistics(office, filterPeriod, pageRequest, "");

            verify(applicationService).getApplicationsForACertainPeriodAndStatus(
                LocalDate.parse("2018-01-01"), LocalDate.parse("2018-12-31"), ApplicationStatus.activeStatuses(), "");
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = {"BOSS", "OFFICE", "APPLICATION_REPORT_VIEW"})
        void ensureAllActivePersonsAreRequestedWhenSortedByStatisticsAttributeByRole(Role role) {

            final LocalDate startDate = LocalDate.parse("2018-01-01");
            final LocalDate endDate = LocalDate.parse("2018-12-31");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person personWithRole = new Person();
            personWithRole.setId(1L);
            personWithRole.setPermissions(List.of(USER, role));

            final Person anyPerson = new Person();
            anyPerson.setId(2L);
            anyPerson.setPermissions(List.of(USER));

            when(reportingPersonService.getAbsenceReportingPersons(eq(personWithRole), eq(new DateRange(startDate, endDate)), any(PersonPageRequest.PersonPageRequestUnpaged.class), eq("")))
                .thenReturn(new PageImpl<>(List.of(anyPerson)));

            final VacationType<?> vacationType = ProvidedVacationType.builder(new StaticMessageSource()).build();
            final List<VacationType<?>> vacationTypes = List.of(vacationType);
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(vacationTypes);

            // actual applications are not of interest. returned list just has to be passed into applicationForLeaveStatisticsBuilder
            final List<Application> applications = List.of(new Application());

            when(applicationService.getApplicationsForACertainPeriodAndStatus(startDate, endDate, ApplicationStatus.activeStatuses(), ""))
                .thenReturn(applications);

            when(applicationForLeaveStatisticsBuilder.build(List.of(anyPerson), startDate, endDate, vacationTypes, applications))
                .thenReturn(Map.of(anyPerson, Optional.of(new ApplicationForLeaveStatistics(anyPerson, vacationTypes))));

            final ApplicationForLeaveStatisticsPageRequest pageRequest = ApplicationForLeaveStatisticsPageRequest.of(0, 10, Sort.by("leftVacationDaysForYear"));
            final Page<ApplicationForLeaveStatistics> statisticsPage = sut.getStatisticsSortedByStatistics(personWithRole, filterPeriod, pageRequest, "");

            assertThat(statisticsPage.getContent()).hasSize(1);
            assertThat(statisticsPage.getContent().getFirst().getPerson()).isEqualTo(anyPerson);
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = {"DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY"})
        void ensureAllActivePersonsAreRequestedWhenSortedByStatisticsAttributeByDepartmentPrivileged(final Role role) {

            final LocalDate startDate = LocalDate.parse("2018-01-01");
            final LocalDate endDate = LocalDate.parse("2018-12-31");
            final FilterPeriod filterPeriod = new FilterPeriod(startDate, endDate);

            final Person departmentManagement = new Person();
            departmentManagement.setId(1L);
            departmentManagement.setPermissions(List.of(USER, role));

            final Person departmentMember = new Person();
            departmentMember.setId(2L);
            departmentMember.setPermissions(List.of(USER));
            departmentMember.setFirstName("Anton");

            final Person departmentMemberTwo = new Person();
            departmentMemberTwo.setId(3L);
            departmentMemberTwo.setPermissions(List.of(USER));
            departmentMemberTwo.setFirstName("Bernd");

            when(reportingPersonService.getAbsenceReportingPersons(eq(departmentManagement), eq(new DateRange(startDate, endDate)), any(PersonPageRequest.PersonPageRequestUnpaged.class), eq("")))
                // note different sorting of persons to requested statistics sorting
                // departmentMember must be second in the expected result
                .thenReturn(new PageImpl<>(List.of(departmentMember, departmentMemberTwo)));

            final VacationType<?> vacationType = ProvidedVacationType.builder(new StaticMessageSource()).build();
            final List<VacationType<?>> vacationTypes = List.of(vacationType);
            when(vacationTypeService.getActiveVacationTypes()).thenReturn(vacationTypes);

            final ApplicationForLeaveStatistics statistics1 = new ApplicationForLeaveStatistics(departmentMember, vacationTypes);
            statistics1.setLeftVacationDaysForYear(BigDecimal.TEN);

            final ApplicationForLeaveStatistics statistics2 = new ApplicationForLeaveStatistics(departmentMemberTwo, vacationTypes);
            statistics2.setLeftVacationDaysForYear(BigDecimal.ZERO);

            // actual applications are not of interest. returned list just has to be passed into applicationForLeaveStatisticsBuilder
            final List<Application> applications = List.of(new Application());

            when(applicationService.getApplicationsForACertainPeriodAndStatus(startDate, endDate, ApplicationStatus.activeStatuses(), ""))
                .thenReturn(applications);

            when(applicationForLeaveStatisticsBuilder.build(List.of(departmentMember, departmentMemberTwo), startDate, endDate, vacationTypes, applications))
                .thenReturn(Map.of(
                    departmentMember, Optional.of(statistics1),
                    departmentMemberTwo, Optional.of(statistics2)
                ));

            final ApplicationForLeaveStatisticsPageRequest pageRequest = ApplicationForLeaveStatisticsPageRequest.of(0, 10, Sort.by("leftVacationDaysForYear"));
            final Page<ApplicationForLeaveStatistics> statisticsPage = sut.getStatisticsSortedByStatistics(departmentManagement, filterPeriod, pageRequest, "");

            assertThat(statisticsPage.getContent()).hasSize(2);
            assertThat(statisticsPage.getContent().getFirst().getPerson()).isEqualTo(departmentMemberTwo);
            assertThat(statisticsPage.getContent().getFirst().getLeftVacationDaysForYear()).isEqualTo(BigDecimal.ZERO);
            assertThat(statisticsPage.getContent().get(1).getPerson()).isEqualTo(departmentMember);
            assertThat(statisticsPage.getContent().get(1).getLeftVacationDaysForYear()).isEqualTo(BigDecimal.TEN);
        }
    }
}
