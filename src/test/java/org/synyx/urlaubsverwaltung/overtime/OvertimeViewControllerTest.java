package org.synyx.urlaubsverwaltung.overtime;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.validation.Errors;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeColor;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeDto;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeViewModelService;
import org.synyx.urlaubsverwaltung.department.Department;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.search.SearchContext;
import org.synyx.urlaubsverwaltung.search.PersonSearchUiFragmentSupplier;
import org.synyx.urlaubsverwaltung.search.PersonSuggestionUrlStrategy;
import org.synyx.urlaubsverwaltung.settings.Settings;
import org.synyx.urlaubsverwaltung.settings.SettingsService;
import org.synyx.urlaubsverwaltung.web.TodayMarker;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarService;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.Year;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static java.time.Duration.ofHours;
import static java.time.Duration.ofMinutes;
import static java.time.Month.APRIL;
import static java.time.Month.DECEMBER;
import static java.time.Month.FEBRUARY;
import static java.time.Month.JULY;
import static java.time.Month.MARCH;
import static java.time.temporal.TemporalAdjusters.lastDayOfYear;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.hasItem;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.Matchers.hasItems;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createApplication;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createVacationType;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.activeStatuses;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.OVERTIME;
import static org.synyx.urlaubsverwaltung.overtime.OvertimeCommentAction.COMMENTED;
import static org.synyx.urlaubsverwaltung.overtime.OvertimeCommentAction.CREATED;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarFactory.fullWorkday;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarFactory.workingTimeCalendar;

@ExtendWith(MockitoExtension.class)
class OvertimeViewControllerTest {

    private OvertimeViewController sut;

    @Mock
    private OvertimeService overtimeService;
    @Mock
    private PersonService personService;
    @Mock
    private OvertimeFormValidator validator;
    @Mock
    private DepartmentService departmentService;
    @Mock
    private ApplicationService applicationService;
    @Mock
    private WorkingTimeCalendarService workingTimeCalendarService;
    @Mock
    private VacationTypeViewModelService vacationTypeViewModelService;
    @Mock
    private SettingsService settingsService;
    @Mock
    private PersonSuggestionUrlStrategy defaultPersonSuggestionUrlStrategy;
    @Mock
    private PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier;

    private final Clock clock = Clock.systemUTC();

    @BeforeEach
    void setUp() {
        sut = new OvertimeViewController(overtimeService, personService, validator, departmentService,
            applicationService, workingTimeCalendarService, vacationTypeViewModelService, settingsService,
            new OvertimePermissionEvaluator(departmentService, settingsService),
            defaultPersonSuggestionUrlStrategy, personSearchUiFragmentSupplier, clock);

        lenient().when(settingsService.getSettings()).thenReturn(new Settings());
    }

    @Nested
    class PersonSearch {

        @Test
        void personSearchUiFragmentSupplier() {
            assertThat(sut.personSearchUiFragmentSupplier()).isSameAs(personSearchUiFragmentSupplier);
        }

        @Test
        void overviewPageLinksToOvertimeOfPerson() {

            final MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRequestURI("/web/overtime");

            final Person suggestion = new Person();
            suggestion.setId(42L);

            final PersonSuggestionUrlStrategy strategy = sut.personSuggestionUrlStrategy();

            final String actual = strategy.buildSuggestionMainLink(suggestion, searchContext(request));
            assertThat(actual).isEqualTo("/web/overtime?person=42");
        }

        @Test
        void overviewPagePreservesYear() {

            final MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRequestURI("/web/overtime");
            request.setParameter("year", "2012");

            final Person suggestion = new Person();
            suggestion.setId(42L);

            final PersonSuggestionUrlStrategy strategy = sut.personSuggestionUrlStrategy();

            final String actual = strategy.buildSuggestionMainLink(suggestion, searchContext(request));
            assertThat(actual).isEqualTo("/web/overtime?person=42&year=2012");
        }

        @Test
        void overviewPageHonoursContextPath() {

            final MockHttpServletRequest request = new MockHttpServletRequest();
            request.setContextPath("/ctx");
            request.setRequestURI("/ctx/web/overtime");

            final Person suggestion = new Person();
            suggestion.setId(42L);

            final PersonSuggestionUrlStrategy strategy = sut.personSuggestionUrlStrategy();

            final String actual = strategy.buildSuggestionMainLink(suggestion, searchContext(request));
            assertThat(actual).isEqualTo("/web/overtime?person=42");
        }

        @Test
        void newPageLinksToNewOvertimeOfPerson() {

            final MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRequestURI("/web/overtime/new");

            final Person suggestion = new Person();
            suggestion.setId(42L);

            final PersonSuggestionUrlStrategy strategy = sut.personSuggestionUrlStrategy();

            final String actual = strategy.buildSuggestionMainLink(suggestion, searchContext(request));
            assertThat(actual).isEqualTo("/web/overtime/new?person=42");
        }

        @Test
        void newPageIgnoresYear() {

            final MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRequestURI("/web/overtime/new");
            request.setParameter("year", "2012");

            final Person suggestion = new Person();
            suggestion.setId(42L);

            final PersonSuggestionUrlStrategy strategy = sut.personSuggestionUrlStrategy();

            final String actual = strategy.buildSuggestionMainLink(suggestion, searchContext(request));
            assertThat(actual).isEqualTo("/web/overtime/new?person=42");
        }

        @Test
        void detailPageDelegatesToMainLinkStrategy() {

            final MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRequestURI("/web/overtime/7");

            final Person suggestion = new Person();
            suggestion.setId(42L);

            final SearchContext context = searchContext(request);
            when(defaultPersonSuggestionUrlStrategy.buildSuggestionMainLink(suggestion, context)).thenReturn("/web/overtime?person=42");

            final PersonSuggestionUrlStrategy strategy = sut.personSuggestionUrlStrategy();

            final String actual = strategy.buildSuggestionMainLink(suggestion, context);
            assertThat(actual).isEqualTo("/web/overtime?person=42");
        }

        @Test
        void editPageDelegatesToMainLinkStrategy() {

            final MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRequestURI("/web/overtime/7/edit");

            final Person suggestion = new Person();
            suggestion.setId(42L);

            final SearchContext context = searchContext(request);
            when(defaultPersonSuggestionUrlStrategy.buildSuggestionMainLink(suggestion, context)).thenReturn("/web/overtime?person=42");

            final PersonSuggestionUrlStrategy strategy = sut.personSuggestionUrlStrategy();

            final String actual = strategy.buildSuggestionMainLink(suggestion, context);
            assertThat(actual).isEqualTo("/web/overtime?person=42");
        }

        private static SearchContext searchContext(HttpServletRequest request) {
            return SearchContext.of(request, null);
        }
    }

    @Test
    void postRecordOvertimeShowsFormIfValidationFails() throws Exception {

        final Person signedInPerson = new Person();
        signedInPerson.setPermissions(List.of(OFFICE));

        final Person overtimePerson = new Person();

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(1337L)).thenReturn(Optional.of(overtimePerson));
        mockSettingsWithOvertimeActive();

        doAnswer(invocation -> {
            Errors errors = invocation.getArgument(1);
            errors.rejectValue("person", "errors");
            return null;
        }).when(validator).validate(any(), any());

        perform(post("/web/overtime").param("person", "1337"))
                .andExpect(model().attribute("overtime", instanceOf(OvertimeFormDto.class)))
                .andExpect(model().attribute("person", overtimePerson))
                .andExpect(view().name("overtime/overtime_form"));

        verify(validator).validate(any(OvertimeFormDto.class), any(Errors.class));
    }

    @Test
    void postUpdateOvertimeShowsFormIfValidationFails() throws Exception {

        final Person signedInPerson = new Person();
        signedInPerson.setPermissions(List.of(OFFICE));

        final Person person = new Person();
        person.setId(1L);

        final Overtime overtime = new Overtime(
            new OvertimeId(1L),
            person.getIdAsPersonId(),
            new DateRange(LocalDate.of(2019, JULY, 2), LocalDate.of(2019, JULY, 2)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.getOvertimeById(any(OvertimeId.class))).thenReturn(Optional.of(overtime));
        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(person.getId())).thenReturn(Optional.of(person));
        doAnswer(invocation -> {
            Errors errors = invocation.getArgument(1);
            errors.rejectValue("person", "errors");
            return null;
        }).when(validator).validate(any(), any());

        mockSettingsWithOvertimeActive();

        perform(post("/web/overtime/5").param("person.id", "1"))
                .andExpect(model().attribute("overtime", instanceOf(OvertimeFormDto.class)))
                .andExpect(view().name("overtime/overtime_form"));
    }

    @Test
    void showPersonalOvertime() throws Exception {

        final Person person = new Person();
        person.setId(5L);
        when(personService.getSignedInUser()).thenReturn(person);

        perform(get("/web/overtime"))
                .andExpect(status().is3xxRedirection())
                .andExpect(view().name("redirect:/web/overtime?person=5"));
    }

    @Test
    void showUsersOvertimeListAndIsAllowedToAddOvertime() throws Exception {

        final long personId = 5;
        final Person person = new Person();
        person.setId(personId);
        when(personService.getPersonByID(personId)).thenReturn(Optional.of(person));
        when(personService.getSignedInUser()).thenReturn(person);

        mockSettingsWithOvertimeActive();

        perform(get("/web/overtime").param("person", "5"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("userIsAllowedToCreateOvertime", is(true)));
    }

    @Test
    void showUsersOvertimeListRejectsYearOutOfRange() throws Exception {

        final long personId = 5;
        final Person person = new Person();
        person.setId(personId);
        when(personService.getPersonByID(personId)).thenReturn(Optional.of(person));
        when(personService.getSignedInUser()).thenReturn(person);

        mockSettingsWithOvertimeActive();

        perform(get("/web/overtime").param("person", "5").param("year", "1000000000"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void showUsersOvertimeListAndIsNotAllowedToAddOvertime() throws Exception {

        final long personId = 5;
        final Person person = new Person();
        person.setId(personId);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(personId)).thenReturn(Optional.of(person));
        when(personService.getSignedInUser()).thenReturn(person);

        mockSettingsWithOvertimeForPrivilegedOnly();

        perform(get("/web/overtime").param("person", "5"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("userIsAllowedToCreateOvertime", is(false)));
    }

    @Test
    void showOvertimeIsAllowed() throws Exception {

        final long personId = 5;
        final Person person = new Person();
        person.setId(personId);
        when(personService.getPersonByID(personId)).thenReturn(Optional.of(person));

        final Person signedInPerson = new Person();
        signedInPerson.setPermissions(List.of(OFFICE));
        when(personService.getSignedInUser()).thenReturn(signedInPerson);

        mockSettingsWithOvertimeActive();

        final LocalDate today = LocalDate.now(clock);
        final int year = today.getYear();

        final Overtime overtime = new Overtime(
            new OvertimeId(1L),
            person.getIdAsPersonId(),
            new DateRange(today, today),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.getOvertimeRecordsForPersonAndYear(person, year)).thenReturn(List.of(overtime));
        when(overtimeService.getTotalOvertimeForPersonAndYear(person, year)).thenReturn(ofHours(1));
        when(overtimeService.getLeftOvertimeForPerson(person)).thenReturn(Duration.ZERO);

        final VacationType<?> vacationTypeOvertime = createVacationType(1L, OVERTIME, new StaticMessageSource());
        final Application overtimeReductionNonEditable = createApplication(person, vacationTypeOvertime, today, today, FULL);
        overtimeReductionNonEditable.setId(2L);
        overtimeReductionNonEditable.setHours(ofHours(8));

        final LocalDate firstDayOfYear = Year.of(year).atDay(1);
        final LocalDate lastDayOfYear = firstDayOfYear.with(lastDayOfYear());
        when(applicationService.getApplicationsForACertainPeriodAndPersonAndVacationCategory(firstDayOfYear, lastDayOfYear, person, activeStatuses(), OVERTIME))
                .thenReturn(List.of(overtimeReductionNonEditable));

        final WorkingTimeCalendar workingTimeCalendarPerson = workingTimeCalendar(today, today, _ -> fullWorkday());
        when(workingTimeCalendarService.getWorkingTimesByPersons(Set.of(person), new DateRange(today, today)))
            .thenReturn(Map.of(person, workingTimeCalendarPerson));

        final OvertimeListRecordDto expectedOvertimeReductionDto = new OvertimeListRecordDto(
            2L,
            today,
            today,
            ofHours(-8),
            Map.of(year, Duration.ofHours(-8)),
            ofHours(2),
            "WAITING",
            "ORANGE",
            "ABSENCE",
            false,
            false
        );

        final OvertimeListRecordDto expectedOvertimeDto = new OvertimeListRecordDto(
            1L,
            today,
            today,
            Duration.ofHours(10),
            Map.of(year, Duration.ofHours(10)),
            ofHours(10),
            "",
            "",
            "OVERTIME",
            false,
            true
        );

        perform(get("/web/overtime").param("person", "5"))
                .andExpect(status().isOk())
                .andExpect(view().name("overtime/overtime_list"))
                .andExpect(model().attribute("currentYear", is(Year.now(clock).getValue())))
                .andExpect(model().attribute("selectedYear", is(Year.now(clock).getValue())))
                .andExpect(model().attribute("person", is(person)))
                .andExpect(model().attribute("overtimeTotal", is(ofHours(1))))
                .andExpect(model().attribute("overtimeTotalLastYear", is(Duration.ZERO)))
                .andExpect(model().attribute("overtimeLeft", is(Duration.ZERO)))
                .andExpect(model().attribute("userIsAllowedToCreateOvertime", is(true)))
                .andExpect(model().attribute("records", hasItems(expectedOvertimeDto, expectedOvertimeReductionDto)));
    }

    @Test
    void showsExternalOvertime() throws Exception {

        final long personId = 5;
        final Person person = new Person();
        person.setId(personId);

        when(personService.getPersonByID(personId)).thenReturn(Optional.of(person));
        when(personService.getSignedInUser()).thenReturn(person);

        mockSettingsWithOvertimeActive();

        final LocalDate today = LocalDate.now(clock);
        final int year = today.getYear();

        final Overtime overtimeExternal = new Overtime(
            new OvertimeId(1L),
            person.getIdAsPersonId(),
            new DateRange(today, today),
            ofHours(10),
            OvertimeType.EXTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.getOvertimeRecordsForPersonAndYear(person, year)).thenReturn(List.of(overtimeExternal));
        when(overtimeService.getTotalOvertimeForPersonAndYear(person, year)).thenReturn(ofHours(1));
        when(overtimeService.getLeftOvertimeForPerson(person)).thenReturn(Duration.ZERO);

        perform(get("/web/overtime").param("person", "5"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("records", hasItems(
                new OvertimeListRecordDto(1L, today, today, ofHours(10), overtimeExternal.getDurationByYear(), ofHours(10), "", "", "OVERTIME", true, false)
            )));
    }

    @Test
    void showOvertimeIsAllowedWithYear() throws Exception {

        final int year = 2012;

        final long personId = 5;
        final Person person = new Person();
        person.setId(personId);
        when(personService.getPersonByID(personId)).thenReturn(Optional.of(person));

        final Person signedInPerson = new Person();
        signedInPerson.setPermissions(List.of(OFFICE));
        when(personService.getSignedInUser()).thenReturn(signedInPerson);

        mockSettingsWithOvertimeActive();

        final Overtime overtime = new Overtime(
            new OvertimeId(1L),
            person.getIdAsPersonId(),
            new DateRange( LocalDate.of(2012, FEBRUARY, 5), LocalDate.of(2012, FEBRUARY, 5)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );
        when(overtimeService.getOvertimeRecordsForPersonAndYear(person, year)).thenReturn(List.of(overtime));

        when(overtimeService.getTotalOvertimeForPersonAndYear(person, year)).thenReturn(ofHours(1));
        when(overtimeService.getTotalOvertimeForPersonBeforeYear(person, year)).thenReturn(ofHours(10));
        when(overtimeService.getLeftOvertimeForPerson(person)).thenReturn(Duration.ZERO);

        final OvertimeListRecordDto listRecordDto = new OvertimeListRecordDto(overtime.id().value(), overtime.startDate(),
                overtime.endDate(), overtime.duration(), overtime.getDurationByYear(), ofHours(20), "", "", "OVERTIME", false, true);

        perform(get("/web/overtime")
                .param("person", "5")
                .param("year", "2012"))
                .andExpect(status().isOk())
                .andExpect(view().name("overtime/overtime_list"))
                .andExpect(model().attribute("currentYear", is(Year.now(clock).getValue())))
                .andExpect(model().attribute("selectedYear", is(2012)))
                .andExpect(model().attribute("person", is(person)))
                .andExpect(model().attribute("overtimeTotal", is(ofHours(1))))
                .andExpect(model().attribute("overtimeLeft", is(Duration.ZERO)))
                .andExpect(model().attribute("overtimeTotalLastYear", is(ofHours(10))))
                .andExpect(model().attribute("records", hasItem(listRecordDto)));
    }

    @Nested
    class RecordsTodayMarker {

        private static final LocalDate TODAY = LocalDate.parse("2026-08-04");

        private Person person;

        @BeforeEach
        void setUpWithFixedClock() {
            sut = new OvertimeViewController(overtimeService, personService, validator, departmentService,
                applicationService, workingTimeCalendarService, vacationTypeViewModelService, settingsService,
                new OvertimePermissionEvaluator(departmentService, settingsService),
                defaultPersonSuggestionUrlStrategy, personSearchUiFragmentSupplier,
                Clock.fixed(TODAY.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));

            person = new Person();
            person.setId(5L);
            when(personService.getPersonByID(5L)).thenReturn(Optional.of(person));
            when(personService.getSignedInUser()).thenReturn(person);
        }

        @Test
        void ensureTodayMarkerIsInFrontOfTheRunningOvertime() throws Exception {
            when(overtimeService.getOvertimeRecordsForPersonAndYear(person, TODAY.getYear())).thenReturn(List.of(
                overtime(1L, TODAY.minusMonths(1), TODAY.minusMonths(1)),
                overtime(2L, TODAY.minusDays(1), TODAY.plusDays(1)),
                overtime(3L, TODAY.plusDays(7), TODAY.plusDays(7))
            ));

            perform(get("/web/overtime").param("person", "5"))
                .andExpect(model().attribute("recordsTodayMarker", equalTo(new TodayMarker(TODAY, 1, Set.of(1)))));
        }

        @Test
        void ensureNoTodayMarkerForAnotherYear() throws Exception {
            final LocalDate lastYear = TODAY.minusYears(1);
            when(overtimeService.getOvertimeRecordsForPersonAndYear(person, lastYear.getYear()))
                .thenReturn(List.of(overtime(1L, lastYear, lastYear)));

            perform(get("/web/overtime").param("person", "5").param("year", String.valueOf(lastYear.getYear())))
                .andExpect(model().attribute("recordsTodayMarker", equalTo(TodayMarker.none())));
        }

        private Overtime overtime(long id, LocalDate startDate, LocalDate endDate) {
            return new Overtime(new OvertimeId(id), person.getIdAsPersonId(), new DateRange(startDate, endDate),
                ofHours(1), OvertimeType.UV_INTERNAL, Instant.now(clock));
        }
    }

    @Test
    void showOvertimeIsNotAllowed() {

        final Person person = new Person();
        person.setId(5L);
        when(personService.getPersonByID(5L)).thenReturn(Optional.of(person));

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        when(personService.getSignedInUser()).thenReturn(signedInPerson);

        assertThatThrownBy(() -> perform(get("/web/overtime").param("person", "5")))
                .hasCause(new AccessDeniedException("User '1' has not the correct permissions to see overtime records of user '5'"));
    }

    @Test
    void showOvertimeDetails() throws Exception {

        final PersonId overtimePersonId = new PersonId(1L);
        final Person overtimePerson = new Person();
        overtimePerson.setId(overtimePersonId.value());
        overtimePerson.setUsername("username");
        overtimePerson.setFirstName("firstname");
        overtimePerson.setLastName("lastname");
        overtimePerson.setEmail("person@example.org");

        final OvertimeId overtimeId = new OvertimeId(2L);
        final LocalDate overtimeEndDate = LocalDate.of(2016, FEBRUARY, 5);

        final Overtime overtime = new Overtime(
           overtimeId,
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2016, FEBRUARY, 5), overtimeEndDate),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.getOvertimeById(overtimeId)).thenReturn(Optional.of(overtime));
        when(personService.getSignedInUser()).thenReturn(overtimePerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(personService.getAllPersonsByIds(Set.of(overtimePersonId))).thenReturn(List.of(overtimePerson));

        final Department department = new Department();
        department.setName("Buchhaltung");
        when(departmentService.getAssignedDepartmentsOfMember(overtimePerson)).thenReturn(List.of(department));

        mockSettingsWithOvertimeActive();

        final OvertimeComment comment = new OvertimeComment(
            new OvertimeCommentId(1L),
            overtimeId.value(),
            CREATED,
            Optional.of(overtimePerson.getIdAsPersonId()),
            Clock.systemUTC().instant(),
            "overtime comment text"
        );
        when(overtimeService.getCommentsForOvertime(overtimeId)).thenReturn(List.of(comment));

        when(overtimeService.getTotalOvertimeForPersonAndYear(overtimePerson, overtimeEndDate.getYear())).thenReturn(ofHours(1));
        when(overtimeService.getLeftOvertimeForPerson(overtimePerson)).thenReturn(Duration.ZERO);

        final OvertimeDetailPersonDto personDto = new OvertimeDetailPersonDto(overtimePerson.getId(), overtimePerson.getEmail(), overtimePerson.getNiceName(), overtimePerson.getInitials(), overtimePerson.getGravatarURL(), false);
        final OvertimeDetailRecordDto record = new OvertimeDetailRecordDto(overtimeId.value(), personDto, overtime.startDate(), overtime.endDate(), overtime.duration(), overtime.getDurationByYear(), LocalDate.ofInstant(overtime.lastModification(), ZoneId.of("Europe/Berlin")), false);
        final OvertimeCommentDto commentDto = new OvertimeCommentDto(new OvertimeCommentPersonDto(overtimePerson.getId(), overtimePerson.getNiceName(), overtimePerson.getInitials(), overtimePerson.getGravatarURL()), comment.action().toString(), comment.createdAt(), comment.text());

        perform(get("/web/overtime/2"))
                .andExpect(status().isOk())
                .andExpect(view().name("overtime/overtime_details"))
                .andExpect(model().attribute("currentYear", is(Year.now(clock).getValue())))
                .andExpect(model().attribute("overtimeTotal", is(ofHours(1))))
                .andExpect(model().attribute("overtimeLeft", is(Duration.ZERO)))
                .andExpect(model().attribute("userIsAllowedToUpdateOvertime", is(true)))
                .andExpect(model().attribute("record", is(record)))
                .andExpect(model().attribute("comments", hasItem(commentDto)))
                .andExpect(model().attribute("departmentsOfPerson", List.of(department)));
    }

    @Test
    void showOvertimeDetailsIsNotAllowed() {

        final Person overtimePerson = new Person();
        overtimePerson.setId(5L);

        final OvertimeId overtimeId = new OvertimeId(2L);
        final Overtime overtime = new Overtime(
            overtimeId,
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2016, FEBRUARY, 5), LocalDate.of(2016, FEBRUARY, 5)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );
        when(overtimeService.getOvertimeById(overtimeId)).thenReturn(Optional.of(overtime));

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));

        assertThatThrownBy(() -> perform(get("/web/overtime/2")))
                .hasCause(new AccessDeniedException("User '1' has not the correct permissions to see overtime records of user '5'"));
    }

    @Test
    void recordOvertimeSignedInUserSame() throws Exception {

        final long personId = 5;
        final Person person = new Person();
        person.setId(personId);
        when(personService.getPersonByID(personId)).thenReturn(Optional.of(person));
        when(personService.getSignedInUser()).thenReturn(person);
        when(vacationTypeViewModelService.getVacationTypeColors()).thenReturn(List.of(new VacationTypeDto(1L, VacationTypeColor.ORANGE)));

        mockSettingsWithOvertimeActive();

        final ResultActions resultActions = perform(get("/web/overtime/new").param("person", "5"));
        resultActions
                .andExpect(status().isOk())
                .andExpect(view().name("overtime/overtime_form"))
                .andExpect(model().attribute("overtime", is(instanceOf(OvertimeFormDto.class))))
                .andExpect(model().attribute("person", is(person)))
                .andExpect(model().attribute("vacationTypeColors", equalTo(List.of(new VacationTypeDto(1L, VacationTypeColor.ORANGE)))));
    }

    @Test
    void recordOvertimeSignedInUserSameButOnlyPrivilegedAreAllowed() {

        final Person person = new Person();
        person.setId(5L);
        person.setPermissions(List.of(USER));

        when(personService.getPersonByID(5L)).thenReturn(Optional.of(person));
        when(personService.getSignedInUser()).thenReturn(person);

        mockSettingsWithOvertimeForPrivilegedOnly();

        assertThatThrownBy(() -> perform(get("/web/overtime/new").param("person", "5")))
                .hasCause(new AccessDeniedException("User '5' has not the correct permissions to record overtime for user '5'"));
    }

    @Test
    void recordOvertimePersonIdIsNull() throws Exception {

        final Person person = new Person();
        when(personService.getSignedInUser()).thenReturn(person);

        mockSettingsWithOvertimeActive();

        final ResultActions resultActions = perform(get("/web/overtime/new"));
        resultActions
                .andExpect(status().isOk())
                .andExpect(view().name("overtime/overtime_form"))
                .andExpect(model().attribute("overtime", is(instanceOf(OvertimeFormDto.class))));
    }

    @Test
    void recordOvertimeSignedInUserIsNotSame() {

        final Person person = new Person();
        person.setId(5L);
        when(personService.getPersonByID(5L)).thenReturn(Optional.of(person));

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        when(personService.getSignedInUser()).thenReturn(signedInPerson);

        mockSettingsWithOvertimeActive();

        assertThatThrownBy(() -> perform(get("/web/overtime/new").param("person", "5")))
                .hasCause(new AccessDeniedException("User '1' has not the correct permissions to record overtime for user '5'"));
    }

    @Test
    void recordOvertimeSignedInUserIsNotSameButOffice() throws Exception {

        final Person overtimePerson = new Person();
        final long overtimePersonId = 1;
        overtimePerson.setId(overtimePersonId);

        final Person signedInPerson = new Person();
        signedInPerson.setId(2L);
        signedInPerson.setPermissions(List.of(OFFICE));

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        final List<Person> activePersons = List.of(signedInPerson, overtimePerson);
        when(personService.getActivePersons()).thenReturn(activePersons);
        when(personService.getPersonByID(overtimePersonId)).thenReturn(Optional.of(overtimePerson));

        mockSettingsWithOvertimeActive();

        final ResultActions resultActions = perform(get("/web/overtime/new").param("person", "1"));
        resultActions
                .andExpect(status().isOk())
                .andExpect(view().name("overtime/overtime_form"))
                .andExpect(model().attribute("overtime", is(instanceOf(OvertimeFormDto.class))))
                .andExpect(model().attribute("persons", is(activePersons)));
    }

    @Test
    void recordOvertimeSignedInUserIsNotSameButPrivileged() throws Exception {

        final Person overtimePerson = new Person();
        final long overtimePersonId = 1;
        overtimePerson.setId(overtimePersonId);

        final Person signedInPerson = new Person();
        signedInPerson.setId(2L);
        signedInPerson.setPermissions(List.of(DEPARTMENT_HEAD));

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        final List<Person> activePersons = List.of(signedInPerson, overtimePerson);
        when(departmentService.getManagedActiveMembersOfPerson(signedInPerson)).thenReturn(activePersons);
        when(departmentService.isDepartmentHeadAllowedToManagePerson(signedInPerson, overtimePerson)).thenReturn(true);
        when(personService.getPersonByID(overtimePersonId)).thenReturn(Optional.of(overtimePerson));

        mockSettingsWithOvertimeForPrivilegedOnly();

        final ResultActions resultActions = perform(get("/web/overtime/new").param("person", "1"));
        resultActions
                .andExpect(status().isOk())
                .andExpect(view().name("overtime/overtime_form"))
                .andExpect(model().attribute("overtime", is(instanceOf(OvertimeFormDto.class))))
                .andExpect(model().attribute("persons", is(activePersons)));
    }

    @Test
    void editOvertime() throws Exception {

        final Person overtimePerson = new Person();
        overtimePerson.setId(1L);

        final OvertimeId overtimeId = new OvertimeId(2L);
        final LocalDate overtimeEndDate = LocalDate.of(2016, FEBRUARY, 5);
        final Overtime overtime = new Overtime(
            new OvertimeId(1L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2016, FEBRUARY, 5), overtimeEndDate),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.getOvertimeById(overtimeId)).thenReturn(Optional.of(overtime));
        when(personService.getSignedInUser()).thenReturn(overtimePerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(vacationTypeViewModelService.getVacationTypeColors()).thenReturn(List.of(new VacationTypeDto(1L, VacationTypeColor.ORANGE)));

        mockSettingsWithOvertimeActive();

        final ResultActions resultActions = perform(get("/web/overtime/2/edit"));
        resultActions
                .andExpect(status().isOk())
                .andExpect(view().name("overtime/overtime_form"))
                .andExpect(model().attribute("overtime", is(instanceOf(OvertimeFormDto.class))))
                .andExpect(model().attribute("person", is(overtimePerson)))
                .andExpect(model().attribute("vacationTypeColors", equalTo(List.of(new VacationTypeDto(1L, VacationTypeColor.ORANGE)))));
    }

    @ParameterizedTest
    @CsvSource({
        "-90, 1, 30, true",
        "-30, 0, 30, true",
        "0, 0, 0, false",
        "59, 0, 59, false",
        "119, 1, 59, false",
        "1500, 25, 0, false",
    })
    void editOvertimeSplitsDurationIntoHoursAndMinutes(long durationMinutes, String hours, int minutes, boolean reduce) throws Exception {

        final Person overtimePerson = new Person();
        overtimePerson.setId(1L);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2016, FEBRUARY, 5), LocalDate.of(2016, FEBRUARY, 5)),
            ofMinutes(durationMinutes),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));
        when(personService.getSignedInUser()).thenReturn(overtimePerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));

        mockSettingsWithOvertimeActive();

        final OvertimeFormDto overtimeFormDto = (OvertimeFormDto) perform(get("/web/overtime/2/edit"))
            .andReturn().getModelAndView().getModel().get("overtime");

        assertThat(overtimeFormDto.getHours()).isEqualByComparingTo(hours);
        assertThat(overtimeFormDto.getMinutes()).isEqualTo(minutes);
        assertThat(overtimeFormDto.isReduce()).isEqualTo(reduce);
    }

    @Test
    void editOvertimeSignedInUserSameButOnlyPrivilegedAreAllowed() {

        final Person overtimePerson = new Person();
        overtimePerson.setId(5L);
        overtimePerson.setPermissions(List.of(USER));

        final OvertimeId overtimeId = new OvertimeId(2L);
        final LocalDate overtimeEndDate = LocalDate.of(2016, FEBRUARY, 5);
        final Overtime overtime = new Overtime(
            new OvertimeId(1L),
            overtimePerson.getIdAsPersonId(),
            new DateRange( LocalDate.of(2016, FEBRUARY, 5), overtimeEndDate),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(overtimePerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(overtimeService.getOvertimeById(overtimeId)).thenReturn(Optional.of(overtime));

        mockSettingsWithOvertimeForPrivilegedOnly();

        assertThatThrownBy(() -> perform(get("/web/overtime/2/edit")))
                .hasCause(new AccessDeniedException("User '5' has not the correct permissions to edit overtime record of user '5'"));
    }

    @Test
    void editOvertimeDifferentPersons() {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);

        final Person overtimePerson = new Person();
        overtimePerson.setId(5L);

        final OvertimeId overtimeId = new OvertimeId(2L);
        final LocalDate overtimeEndDate = LocalDate.of(2016, FEBRUARY, 5);
        final Overtime overtime = new Overtime(
            new OvertimeId(1L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2016, FEBRUARY, 5), overtimeEndDate),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(overtimeService.getOvertimeById(overtimeId)).thenReturn(Optional.of(overtime));

        mockSettingsWithOvertimeActive();

        assertThatThrownBy(() -> perform(get("/web/overtime/2/edit")))
                .hasCause(new AccessDeniedException("User '1' has not the correct permissions to edit overtime record of user '5'"));
    }

    @Test
    void editOvertimeDifferentPersonsButOffice() throws Exception {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        signedInPerson.setPermissions(List.of(OFFICE));

        final Person overtimePerson = new Person();
        overtimePerson.setId(2L);

        final OvertimeId overtimeId = new OvertimeId(2L);
        final LocalDate overtimeEndDate = LocalDate.of(2016, FEBRUARY, 5);
        final Overtime overtime = new Overtime(
            new OvertimeId(1L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2016, FEBRUARY, 5), overtimeEndDate),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.getOvertimeById(overtimeId)).thenReturn(Optional.of(overtime));
        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        mockSettingsWithOvertimeActive();

        perform(get("/web/overtime/2/edit"))
                .andExpect(status().isOk())
                .andExpect(view().name("overtime/overtime_form"))
                .andExpect(model().attribute("canAddOvertimeForAnotherUser", true));
    }

    @Test
    void ensureNewOvertimeDoesNotShowReductionWhenFeatureIsDisabled() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        when(personService.getSignedInUser()).thenReturn(person);

        mockSettingsWithOvertimeReductionDisabled();

        final ResultActions resultActions = perform(get("/web/overtime/new"));
        resultActions
                .andExpect(status().isOk())
                .andExpect(model().attribute("overtimeReductionPossible", is(false)));
    }

    @Test
    void createOvertimeRecord() throws Exception {

        final PersonId overtimePersonId = new PersonId(4L);
        final Person overtimePerson = new Person();
        overtimePerson.setId(overtimePersonId.value());

        when(personService.getSignedInUser()).thenReturn(overtimePerson);

        final LocalDate startDate = LocalDate.of(2019, JULY, 2);
        final LocalDate endDate = LocalDate.of(2019, JULY, 2);
        final DateRange dateRange = new DateRange(startDate, endDate);
        final Duration duration = ofHours(8);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(startDate, endDate),
            duration,
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.createOvertime(overtimePersonId, dateRange, duration, overtimePersonId, "To much work")).thenReturn(overtime);

        mockSettingsWithOvertimeActive();

        final ResultActions resultActions = perform(
                post("/web/overtime")
                        .param("person.id", "4")
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        );

        resultActions
                .andExpect(status().is3xxRedirection())
                .andExpect(view().name("redirect:/web/overtime/2"))
                .andExpect(flash().attribute("overtimeRecord", "CREATED"));
    }

    @Test
    void createOvertimeRecordValidatesANewRecordEvenIfTheFormSendsAnId() throws Exception {

        final PersonId overtimePersonId = new PersonId(4L);
        final Person overtimePerson = new Person();
        overtimePerson.setId(overtimePersonId.value());

        when(personService.getSignedInUser()).thenReturn(overtimePerson);

        final DateRange dateRange = new DateRange(LocalDate.of(2019, JULY, 2), LocalDate.of(2019, JULY, 2));
        final Overtime overtime = new Overtime(new OvertimeId(2L), overtimePersonId, dateRange, ofHours(8), OvertimeType.UV_INTERNAL, Instant.now(clock));
        when(overtimeService.createOvertime(overtimePersonId, dateRange, ofHours(8), overtimePersonId, "To much work")).thenReturn(overtime);

        mockSettingsWithOvertimeActive();

        perform(
                post("/web/overtime")
                        .param("id", "7")
                        .param("person.id", "4")
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        ).andExpect(status().is3xxRedirection());

        // with the id of an existing record the maximum overtime check would subtract that record
        final ArgumentCaptor<OvertimeFormDto> validated = ArgumentCaptor.forClass(OvertimeFormDto.class);
        verify(validator).validate(validated.capture(), any(Errors.class));
        assertThat(validated.getValue().getId()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"25.03.2022", "25.03.22", "25.3.2022", "25.3.22", "1.4.22"})
    void ensureCreateOvertimeRecordSucceedsWithDateFormat(String givenDate) throws Exception {

        final PersonId overtimePersonId = new PersonId(4L);
        final Person overtimePerson = new Person();
        overtimePerson.setId(overtimePersonId.value());
        when(personService.getSignedInUser()).thenReturn(overtimePerson);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2022, MARCH, 1), LocalDate.of(2022, APRIL, 28)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.createOvertime(any(PersonId.class), any(DateRange.class), any(Duration.class), any(PersonId.class), anyString()))
            .thenReturn(overtime);

        mockSettingsWithOvertimeActive();

        final ResultActions resultActions = perform(
                post("/web/overtime")
                        .param("person.id", "4")
                        .param("startDate", givenDate)
                        .param("endDate", givenDate)
                        .param("hours", "8")
                        .param("comment", "To much work")
        );

        resultActions
                .andExpect(status().is3xxRedirection())
                .andExpect(view().name("redirect:/web/overtime/2"))
                .andExpect(flash().attribute("overtimeRecord", "CREATED"));
    }

    @Test
    void ensureCreateOvertimeValidationErrorPageDoesNotShowReductionWhenFeatureIsDisabled() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        when(personService.getSignedInUser()).thenReturn(person);
        when(vacationTypeViewModelService.getVacationTypeColors()).thenReturn(List.of(new VacationTypeDto(1L, VacationTypeColor.ORANGE)));

        mockSettingsWithOvertimeReductionDisabled();

        doAnswer(invocation -> {
            Errors errors = invocation.getArgument(1);
            errors.rejectValue("person", "errors");
            return null;
        }).when(validator).validate(any(), any());

        final ResultActions resultActions = perform(
                post("/web/overtime")
                        .param("person.id", "1")
                        .param("startDate", "02.07.2021")
                        .param("endDate", "02.07.2021")
                        .param("hours", "8")
                        .param("reduce", "true")
        );

        resultActions
                .andExpect(status().isOk())
                .andExpect(model().attribute("overtimeReductionPossible", is(false)))
                .andExpect(model().attribute("vacationTypeColors", equalTo(List.of(new VacationTypeDto(1L, VacationTypeColor.ORANGE)))));
    }

    @Test
    void createOvertimeRecordButOnlyPrivilegedAreAllowed() {

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);
        overtimePerson.setPermissions(List.of(USER));
        when(personService.getSignedInUser()).thenReturn(overtimePerson);

        mockSettingsWithOvertimeForPrivilegedOnly();

        assertThatThrownBy(() -> perform(
                post("/web/overtime")
                        .param("person.id", "4")
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        )).hasCause(new AccessDeniedException("User '4' has not the correct permissions to record overtime for user '4'"));
    }

    @Test
    void ensureOvertimeHoursCanBeLessThanZero() throws Exception {

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);
        when(personService.getSignedInUser()).thenReturn(overtimePerson);

        mockSettingsWithOvertimeActive();

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2020, DECEMBER, 18), LocalDate.of(2020, DECEMBER, 18)),
            ofHours(-10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.createOvertime(any(PersonId.class), any(DateRange.class),any(Duration.class), any(PersonId.class), isNull()))
            .thenReturn(overtime);

        perform(
                post("/web/overtime")
                        .param("person.id", "4")
                        .param("startDate", "18.12.2020")
                        .param("endDate", "18.12.2020")
                        .param("hours", "-8")
        )
                .andExpect(status().is3xxRedirection())
                .andExpect(view().name("redirect:/web/overtime/2"))
                .andExpect(flash().attribute("overtimeRecord", "CREATED"));
    }

    @Test
    void ensureOvertimeMinutesCanBeLessThanZero() throws Exception {

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);
        when(personService.getSignedInUser()).thenReturn(overtimePerson);

        mockSettingsWithOvertimeActive();

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2020, DECEMBER, 18), LocalDate.of(2020, DECEMBER, 18)),
            ofMinutes(-30),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.createOvertime(any(PersonId.class), any(DateRange.class), any(Duration.class), any(PersonId.class), isNull(String.class)))
            .thenReturn(overtime);

        perform(
                post("/web/overtime")
                        .param("person.id", "4")
                        .param("startDate", "18.12.2020")
                        .param("endDate", "18.12.2020")
                        .param("minutes", "-30")
        )
                .andExpect(status().is3xxRedirection())
                .andExpect(view().name("redirect:/web/overtime/2"))
                .andExpect(flash().attribute("overtimeRecord", "CREATED"));
    }

    @Test
    void createOvertimeRecordNotSamePerson() {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        when(personService.getSignedInUser()).thenReturn(signedInPerson);

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);

        mockSettingsWithOvertimeActive();

        assertThatThrownBy(() -> perform(
                post("/web/overtime")
                        .param("person.id", "4")
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        )).hasCause(new AccessDeniedException("User '1' has not the correct permissions to record overtime for user '4'"));
    }

    @Test
    void createOvertimeRecordNotSamePersonButOffice() throws Exception {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        signedInPerson.setPermissions(List.of(USER, OFFICE));
        when(personService.getSignedInUser()).thenReturn(signedInPerson);

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2019, JULY, 2), LocalDate.of(2019, JULY, 2)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.createOvertime(any(PersonId.class), any(DateRange.class), any(Duration.class), any(PersonId.class), anyString()))
            .thenReturn(overtime);

        mockSettingsWithOvertimeActive();

        final ResultActions resultActions = perform(
                post("/web/overtime")
                        .param("person.id", "4")
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        );

        resultActions
                .andExpect(status().is3xxRedirection())
                .andExpect(view().name("redirect:/web/overtime/2"))
                .andExpect(flash().attribute("overtimeRecord", "CREATED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"25.03.2022", "25.03.22", "25.3.2022", "25.3.22", "1.4.22"})
    void updateOvertimeWithDateSucceeds(String givenDate) throws Exception {

        final PersonId overtimePersonId = new PersonId(4L);
        final Person overtimePerson = new Person();
        overtimePerson.setId(overtimePersonId.value());

        final LocalDate startDate = LocalDate.of(2022, MARCH, 1);
        final LocalDate endDate = LocalDate.of(2022, APRIL, 28);
        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(startDate, endDate),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));
        when(personService.getSignedInUser()).thenReturn(overtimePerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));

        when(overtimeService.updateOvertime(any(OvertimeId.class), any(DateRange.class), any(Duration.class), any(PersonId.class), anyString()))
            .thenReturn(overtime);

        mockSettingsWithOvertimeActive();

        final ResultActions resultActions = perform(
                post("/web/overtime/2")
                        .param("id", "2")
                        .param("person.id", "4")
                        .param("startDate", givenDate)
                        .param("endDate", givenDate)
                        .param("hours", "8")
                        .param("comment", "To much work")
        );

        resultActions
                .andExpect(status().is3xxRedirection())
                .andExpect(view().name("redirect:/web/overtime/2"))
                .andExpect(flash().attribute("overtimeRecord", "EDITED"));
    }

    @Test
    void ensureUpdateOvertimePageDoesNotShowReductionWhenFeatureIsDisabled() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(OFFICE));

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            person.getIdAsPersonId(),
            new DateRange(LocalDate.of(2019, JULY, 2), LocalDate.of(2019, JULY, 2)),
            ofHours(8),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(person);
        when(personService.getPersonByID(person.getId())).thenReturn(Optional.of(person));
        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));

        mockSettingsWithOvertimeReductionDisabled();

        perform(get("/web/overtime/2/edit"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("overtimeReductionPossible", is(false)));
    }

    @Test
    void ensureUpdateOvertimeValidationErrorPageDoesNotShowReductionWhenFeatureIsDisabled() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(OFFICE));

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            person.getIdAsPersonId(),
            new DateRange(LocalDate.of(2021, JULY, 2), LocalDate.of(2021, JULY, 2)),
            ofHours(8),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));
        when(personService.getSignedInUser()).thenReturn(person);
        when(personService.getPersonByID(person.getId())).thenReturn(Optional.of(person));
        when(vacationTypeViewModelService.getVacationTypeColors()).thenReturn(List.of(new VacationTypeDto(1L, VacationTypeColor.ORANGE)));

        mockSettingsWithOvertimeReductionDisabled();

        doAnswer(invocation -> {
            Errors errors = invocation.getArgument(1);
            errors.rejectValue("person", "errors");
            return null;
        }).when(validator).validate(any(), any());

        final ResultActions resultActions = perform(
                post("/web/overtime/2")
                        .param("person.id", "1")
                        .param("startDate", "02.07.2021")
                        .param("endDate", "02.07.2021")
                        .param("hours", "8")
                        .param("reduce", "true")
        );
        resultActions
                .andExpect(status().isOk())
                .andExpect(model().attribute("overtimeReductionPossible", is(false)))
                .andExpect(model().attribute("vacationTypeColors", equalTo(List.of(new VacationTypeDto(1L, VacationTypeColor.ORANGE)))));
    }

    @Test
    void updateOvertimeRecordButOnlyPrivilegedAreAllowed() {

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);
        overtimePerson.setPermissions(List.of(USER));

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2021, JULY, 2), LocalDate.of(2021, JULY, 2)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(overtimePerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));

        mockSettingsWithOvertimeForPrivilegedOnly();

        assertThatThrownBy(() -> perform(
                post("/web/overtime/2")
                        .param("id", "2")
                        .param("person.id", "4")
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        )).hasCause(new AccessDeniedException("User '4' has not the correct permissions to edit overtime record of user '4'"));
    }

    @Test
    void updateOvertimeIsNotSamePerson() {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2021, JULY, 2), LocalDate.of(2021, JULY, 2)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));

        mockSettingsWithOvertimeActive();

        assertThatThrownBy(() -> perform(
                post("/web/overtime/2")
                        .param("id", "2")
                        .param("person.id", "4")
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        )).hasCause(new AccessDeniedException("User '1' has not the correct permissions to edit overtime record of user '4'"));
    }

    @Test
    void updateOvertimeIsNotSamePersonButOffice() throws Exception {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        signedInPerson.setPermissions(List.of(OFFICE));

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2021, JULY, 2), LocalDate.of(2021, JULY, 2)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));

        when(overtimeService.updateOvertime(any(OvertimeId.class), any(DateRange.class), any(Duration.class), any(PersonId.class), anyString()))
            .thenReturn(overtime);

        mockSettingsWithOvertimeActive();

        final ResultActions resultActions = perform(
                post("/web/overtime/2")
                        .param("id", "2")
                        .param("person.id", "4")
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        );

        resultActions
                .andExpect(status().is3xxRedirection())
                .andExpect(view().name("redirect:/web/overtime/2"))
                .andExpect(flash().attribute("overtimeRecord", "EDITED"));
    }

    @Test
    void updateOvertimeRecordAsOfficeChangingOvertimePerson() throws Exception {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        signedInPerson.setPermissions(List.of(OFFICE));

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2021, JULY, 2), LocalDate.of(2021, JULY, 2)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));

        mockSettingsWithOvertimeActive();

        final String otherPersonId = "5";
        perform(
                post("/web/overtime/2")
                        .param("id", "2")
                        .param("person.id", otherPersonId)
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        )
                .andExpect(status().is3xxRedirection())
                .andExpect(view().name("redirect:/web/overtime/2"))
                .andExpect(flash().attribute("overtimeRecord", "EDITED"));

        // the person of the form is ignored, the record of its real owner is updated
        verify(personService, never()).getPersonByID(5L);
        verify(overtimeService).updateOvertime(
            new OvertimeId(2L),
            new DateRange(LocalDate.of(2019, JULY, 2), LocalDate.of(2019, JULY, 2)),
            ofHours(8),
            signedInPerson.getIdAsPersonId(),
            "To much work"
        );
    }

    @Test
    void updateOvertimeRecordValidatesTheSavedRecordOfItsOwner() throws Exception {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        signedInPerson.setPermissions(List.of(OFFICE));

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2021, JULY, 2), LocalDate.of(2021, JULY, 2)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));

        mockSettingsWithOvertimeActive();

        perform(
                post("/web/overtime/2")
                        .param("id", "7")
                        .param("person.id", "5")
                        .param("startDate", "02.07.2019")
                        .param("endDate", "02.07.2019")
                        .param("hours", "8")
                        .param("comment", "To much work")
        ).andExpect(status().is3xxRedirection());

        final ArgumentCaptor<OvertimeFormDto> validated = ArgumentCaptor.forClass(OvertimeFormDto.class);
        verify(validator).validate(validated.capture(), any(Errors.class));
        assertThat(validated.getValue().getId()).isEqualTo(2L);
        assertThat(validated.getValue().getPerson()).isSameAs(overtimePerson);
    }

    @Test
    void addCommentWithUnknownOvertimeIdThrowsUnknownOvertimeForLeaveException() {

        assertThatThrownBy(() ->
                perform(post("/web/overtime/12345/comment"))
        ).hasCauseInstanceOf(UnknownOvertimeException.class);
    }

    @Test
    void addCommentThrowsAccessDeniedIfPersonHasNotEnoughPermissions() {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        signedInPerson.setPermissions(List.of(USER));

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2021, JULY, 2), LocalDate.of(2021, JULY, 2)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));

        mockSettingsWithOvertimeActive();

        assertThatThrownBy(() ->
                perform(post("/web/overtime/2/comment"))
        ).hasCauseInstanceOf(AccessDeniedException.class);
    }

    @Test
    void addCommentCreatesAnComment() throws Exception {

        final Person signedInPerson = new Person();
        signedInPerson.setId(1L);
        signedInPerson.setPermissions(List.of(OFFICE));

        final Person overtimePerson = new Person();
        overtimePerson.setId(4L);

        final Overtime overtime = new Overtime(
            new OvertimeId(2L),
            overtimePerson.getIdAsPersonId(),
            new DateRange(LocalDate.of(2021, JULY, 2), LocalDate.of(2021, JULY, 2)),
            ofHours(10),
            OvertimeType.UV_INTERNAL,
            Instant.now(clock)
        );

        when(personService.getSignedInUser()).thenReturn(signedInPerson);
        when(personService.getPersonByID(overtimePerson.getId())).thenReturn(Optional.of(overtimePerson));
        when(overtimeService.getOvertimeById(new OvertimeId(2L))).thenReturn(Optional.of(overtime));

        mockSettingsWithOvertimeActive();

        perform(
                post("/web/overtime/2/comment")
                        .param("text", "comment")
        )
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/web/overtime/2"));

        verify(overtimeService).saveComment(new OvertimeId(2L), COMMENTED, "comment", signedInPerson);
    }

    private void mockSettingsWithOvertimeActive() {
        final Settings settings = new Settings();
        settings.getOvertimeSettings().setOvertimeActive(true);
        when(settingsService.getSettings()).thenReturn(settings);
    }

    private void mockSettingsWithOvertimeForPrivilegedOnly() {
        final Settings settings = new Settings();
        settings.getOvertimeSettings().setOvertimeActive(true);
        settings.getOvertimeSettings().setOvertimeWritePrivilegedOnly(true);
        when(settingsService.getSettings()).thenReturn(settings);
    }

    private void mockSettingsWithOvertimeReductionDisabled() {
        final Settings settings = new Settings();
        settings.getOvertimeSettings().setOvertimeActive(true);
        settings.getOvertimeSettings().setOvertimeReductionWithoutApplicationActive(false);
        when(settingsService.getSettings()).thenReturn(settings);
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return standaloneSetup(sut).build().perform(builder);
    }
}
