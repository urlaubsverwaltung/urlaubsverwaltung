package org.synyx.urlaubsverwaltung.sicknote.sickdays;


import jakarta.servlet.http.HttpServletRequest;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.data.autoconfigure.web.DataWebProperties;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;
import org.springframework.security.access.AccessDeniedException;
import org.junit.jupiter.params.provider.EnumSource;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;
import org.synyx.urlaubsverwaltung.search.PageableSearchQuery;
import org.synyx.urlaubsverwaltung.search.SearchContext;
import org.synyx.urlaubsverwaltung.search.PersonSearchUiFragmentSupplier;
import org.synyx.urlaubsverwaltung.search.PersonSuggestionUrlStrategy;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknotetype.SickNoteType;
import org.synyx.urlaubsverwaltung.web.DateFormatAware;
import org.synyx.urlaubsverwaltung.web.FilterPeriod;
import org.synyx.urlaubsverwaltung.web.html.HtmlOptgroupDto;
import org.synyx.urlaubsverwaltung.web.html.HtmlOptionDto;
import org.synyx.urlaubsverwaltung.web.html.HtmlSelectDto;
import org.synyx.urlaubsverwaltung.web.html.PaginationDto;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static java.math.BigDecimal.ZERO;
import static java.time.Month.APRIL;
import static java.time.Month.DECEMBER;
import static java.time.Month.FEBRUARY;
import static java.time.Month.JANUARY;
import static java.time.Month.MARCH;
import static java.time.Month.MAY;
import static java.time.temporal.TemporalAdjusters.firstDayOfYear;
import static java.time.temporal.TemporalAdjusters.lastDayOfYear;
import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.data.domain.Sort.Direction.ASC;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.USER;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory.SICK_NOTE;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory.SICK_NOTE_CHILD;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.ACTIVE;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarFactory.workingTimeCalendarMondayToSunday;

@ExtendWith(MockitoExtension.class)
class SickDaysOverviewViewControllerTest {

    private SickDaysOverviewViewController sut;

    @Mock
    private SickDaysStatisticsService sickDaysStatisticsService;
    @Mock
    private PersonService personService;
    @Mock
    private ReportingPersonService reportingPersonService;
    @Mock
    private DateFormatAware dateFormatAware;
    @Mock
    private PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier;
    @Mock
    private DataWebProperties dataWebProperties;

    final DataWebProperties.Pageable pageableProperties = new DataWebProperties.Pageable();

    private static final Clock clock = Clock.systemUTC();

    @BeforeEach
    void setUp() {
        pageableProperties.setOneIndexedParameters(true);
        pageableProperties.setPageParameter("page");
        lenient().when(dataWebProperties.getPageable()).thenReturn(pageableProperties);

        sut = new SickDaysOverviewViewController(sickDaysStatisticsService, personService, reportingPersonService, dateFormatAware,
            personSearchUiFragmentSupplier, dataWebProperties, clock);
    }

    @Nested
    class PersonSearch {

        @Test
        void personSearchUiFragmentSupplier() {
            assertThat(sut.personSearchUiFragmentSupplier()).isSameAs(personSearchUiFragmentSupplier);
        }

        @Test
        void linksToSickDaysOverviewWithPerson() {

            final MockHttpServletRequest request = new MockHttpServletRequest();

            final Person suggestion = new Person();
            suggestion.setId(42L);
            suggestion.setFirstName("Bruce");
            suggestion.setLastName("Wayne");

            final PersonSuggestionUrlStrategy strategy = sut.personSuggestionUrlStrategy();

            final String actual = strategy.buildSuggestionMainLink(suggestion, searchContext(request));
            assertThat(actual).isEqualTo("/web/sickdays?query=Bruce+Wayne");
        }

        private static SearchContext searchContext(HttpServletRequest request) {
            return SearchContext.of(request, null);
        }
    }

    private static Stream<Arguments> dateInputAndIsoDateTuple() {
        final int year = clockYear();
        return Stream.of(
            Arguments.of("25.03.%s".formatted(year), LocalDate.of(year, MARCH, 25)),
            Arguments.of("25.03.%s".formatted(year - 2000), LocalDate.of(year, MARCH, 25)),
            Arguments.of("25.3.%s".formatted(year), LocalDate.of(year, MARCH, 25)),
            Arguments.of("25.3.%s".formatted(year - 2000), LocalDate.of(year, MARCH, 25)),
            Arguments.of("1.4.%s".formatted(year - 2000), LocalDate.of(year, APRIL, 1))
        );
    }

    @Test
    void ensureErrorHandlingWhenStartDateIsAfterToDate() {

        when(personService.getSignedInUser()).thenReturn(new Person());

        final Locale locale = Locale.GERMAN;
        final int year = clockYear();

        final String fromDateIsoString = year + "-03-01";
        final LocalDate fromDate = LocalDate.parse(fromDateIsoString);

        final String toDateIsoString = year + "-01-01";
        final LocalDate toDate = LocalDate.parse(toDateIsoString);

        when(dateFormatAware.parse(fromDateIsoString, locale)).thenReturn(Optional.of(fromDate));
        when(dateFormatAware.parse(toDateIsoString, locale)).thenReturn(Optional.of(toDate));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .locale(locale)
            .param("from", fromDateIsoString)
            .param("to", toDateIsoString)
            .exchange();

        final PageImpl<SickDaysOverviewDto> page = new PageImpl<>(List.of(), defaultSickDaysPageable(), 0);
        final String filterQuery = "?from=%s&to=%s&query=&sort=person.firstName,ASC&size=20".formatted(fromDateIsoString, toDateIsoString);
        final PaginationDto<SickDaysOverviewDto> pagination = new PaginationDto<>(page, filterQuery, pageableProperties);

        assertThat(result)
            .hasStatusOk()
            .hasViewName("sicknote/sick_days")
            .model()
            .containsEntry("today", LocalDate.now(clock))
            .containsEntry("from", fromDate)
            .containsEntry("to", toDate)
            .containsEntry("sortSelect", expectedPersonSortSelect())
            .containsEntry("period", new FilterPeriod(fromDate, toDate))
            .containsEntry("errorPeriod", "sicknotes.daysOverview.sickDays.error.endDateBeforeStartDate")
            .containsEntry("statisticsPagination", pagination);
    }

    @Test
    void ensureErrorHandlingWhenPeriodIsLongerThanThreeYears() {

        when(personService.getSignedInUser()).thenReturn(new Person());

        final Locale locale = Locale.GERMAN;

        final String fromDateIsoString = "2026-01-01";
        final LocalDate fromDate = LocalDate.parse(fromDateIsoString);

        final String toDateIsoString = "+999999998-12-31";
        final LocalDate toDate = LocalDate.parse(toDateIsoString);

        when(dateFormatAware.parse(fromDateIsoString, locale)).thenReturn(Optional.of(fromDate));
        when(dateFormatAware.parse(toDateIsoString, locale)).thenReturn(Optional.of(toDate));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .locale(locale)
            .param("from", fromDateIsoString)
            .param("to", toDateIsoString)
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .hasViewName("sicknote/sick_days")
            .model()
            .containsEntry("period", new FilterPeriod(fromDate, toDate))
            .containsEntry("errorPeriod", "sicknotes.daysOverview.sickDays.error.periodTooLong");

        verifyNoInteractions(sickDaysStatisticsService);
    }

    @Test
    void periodsSickNotesLinksOnlyThePersonsWhoseOverviewTheSignedInUserMayOpen() {

        final Person signedInUser = new Person("signed-in", "In", "Signed", "signed-in@example.org");
        signedInUser.setId(1L);
        when(personService.getSignedInUser()).thenReturn(signedInUser);

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(2L);
        final SickDaysDetailedStatistics statistic = new SickDaysDetailedStatistics("42", person, List.of(), List.of());
        when(sickDaysStatisticsService.getAll(any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of(statistic)));
        when(reportingPersonService.getIdsOfPersonsWithOverview(signedInUser, List.of(person))).thenReturn(Set.of(2L));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .model()
            .containsEntry("personIdsWithOverview", Set.of(2L));
    }

    @ParameterizedTest
    @MethodSource("dateInputAndIsoDateTuple")
    void correctlyMapsCustomFormatOfFromDate(String givenDateString, LocalDate givenDate) {

        when(personService.getSignedInUser()).thenReturn(new Person());

        final Locale locale = Locale.GERMAN;
        final int year = clockYear();

        when(sickDaysStatisticsService.getAll(any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));
        when(dateFormatAware.parse(givenDateString, locale)).thenReturn(Optional.of(givenDate));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .locale(locale)
            .param("from", givenDateString)
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .hasViewName("sicknote/sick_days")
            .model()
            .containsEntry("today", LocalDate.now(clock))
            .containsEntry("from", givenDate)
            .containsEntry("to", LocalDate.of(year, DECEMBER, 31))
            .containsEntry("sortSelect", expectedPersonSortSelect());
    }

    @ParameterizedTest
    @MethodSource("dateInputAndIsoDateTuple")
    void correctlyMapsCustomFormatOfToDate(String givenDateString, LocalDate givenDate) {

        when(personService.getSignedInUser()).thenReturn(new Person());

        final Locale locale = Locale.GERMAN;

        final int year = clockYear();
        final LocalDate fromDate = LocalDate.of(year, JANUARY, 1);

        when(sickDaysStatisticsService.getAll(any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        when(dateFormatAware.parse(any(), eq(locale))).thenReturn(Optional.of(fromDate));
        when(dateFormatAware.parse(givenDateString, locale)).thenReturn(Optional.of(givenDate));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .locale(locale)
            .param("to", givenDateString)
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .hasViewName("sicknote/sick_days")
            .model()
            .containsEntry("today", LocalDate.now(clock))
            .containsEntry("from", fromDate)
            .containsEntry("to", givenDate)
            .containsEntry("sortSelect", expectedPersonSortSelect());
    }

    @Test
    void correctlySetsDefaultFilterInViewModel() {

        when(personService.getSignedInUser()).thenReturn(new Person());

        final int year = Year.now(clock).getValue();

        when(sickDaysStatisticsService.getAll(any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .hasViewName("sicknote/sick_days")
            .model()
            .containsEntry("today", LocalDate.now(clock))
            .containsEntry("from", LocalDate.of(year, JANUARY, 1))
            .containsEntry("to", LocalDate.of(year, DECEMBER, 31))
            .containsEntry("sortSelect", expectedPersonSortSelect());
    }

    @Test
    void periodsSickNotesWithDateRangeWithRole() {

        final Locale locale = Locale.GERMAN;

        final Person office = new Person();
        office.setId(1L);
        office.setPermissions(List.of(USER, OFFICE));
        when(personService.getSignedInUser()).thenReturn(office);

        final Person person = new Person();
        person.setId(1L);
        person.setFirstName("FirstName one");
        person.setLastName("LastName one");
        person.setPermissions(List.of(USER));

        final Person person2 = new Person();
        person2.setId(2L);
        person2.setFirstName("FirstName two");
        person2.setLastName("LastName two");
        person2.setPermissions(List.of(USER));

        final Person person3 = new Person();
        person3.setId(3L);
        person3.setFirstName("FirstName three");
        person3.setLastName("LastName three");
        person3.setPermissions(List.of(USER));

        final WorkingTimeCalendar workingTimeCalendar = workingTimeCalendarMondayToSunday(
            LocalDate.of(2019, JANUARY, 1),
            LocalDate.of(2019, DECEMBER, 31)
        );

        final SickNoteType childSickType = new SickNoteType();
        childSickType.setCategory(SICK_NOTE_CHILD);

        final SickNote childSickNote = SickNote.builder()
            .startDate(LocalDate.of(2019, FEBRUARY, 1))
            .endDate(LocalDate.of(2019, MARCH, 1))
            .dayLength(FULL)
            .status(ACTIVE)
            .sickNoteType(childSickType)
            .person(person)
            .aubStartDate(LocalDate.of(2019, FEBRUARY, 10))
            .aubEndDate(LocalDate.of(2019, FEBRUARY, 15))
            .workingTimeCalendar(workingTimeCalendar)
            .build();

        final SickNoteType sickType = new SickNoteType();
        sickType.setCategory(SICK_NOTE);

        final SickNote sickNote = SickNote.builder()
            .startDate(LocalDate.of(2019, APRIL, 1))
            .endDate(LocalDate.of(2019, MAY, 1))
            .dayLength(FULL)
            .status(ACTIVE)
            .sickNoteType(sickType)
            .person(person2)
            .aubStartDate(LocalDate.of(2019, APRIL, 10))
            .aubEndDate(LocalDate.of(2019, APRIL, 20))
            .workingTimeCalendar(workingTimeCalendar)
            .build();

        final LocalDate requestStartDate = LocalDate.of(2019, FEBRUARY, 11);
        final LocalDate requestEndDate = LocalDate.of(2019, APRIL, 15);

        final PageableSearchQuery pageableSearchQuery =
            new PageableSearchQuery(PageRequest.of(2, 50, Sort.by(ASC, "person.firstName")), "");

        final SickDaysDetailedStatistics statisticsPersonOne = new SickDaysDetailedStatistics("0000001337", person, List.of(sickNote), List.of());
        final SickDaysDetailedStatistics statisticsPersonTwo = new SickDaysDetailedStatistics("0000000042", person2, List.of(childSickNote), List.of());
        final SickDaysDetailedStatistics statisticsPersonThree = new SickDaysDetailedStatistics("0000000021", person3, List.of(), List.of());

        when(sickDaysStatisticsService.getAll(office, requestStartDate, requestEndDate, pageableSearchQuery))
            .thenReturn(new PageImpl<>(List.of(statisticsPersonOne, statisticsPersonTwo, statisticsPersonThree)));

        when(dateFormatAware.parse(requestStartDate.toString(), locale)).thenReturn(Optional.of(requestStartDate));
        when(dateFormatAware.parse(requestEndDate.toString(), locale)).thenReturn(Optional.of(requestEndDate));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .locale(locale)
            .param("from", requestStartDate.toString())
            .param("to", requestEndDate.toString())
            .param("page", "2")
            .param("size", "50")
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .hasViewName("sicknote/sick_days")
            .model()
            .containsEntry("showPersonnelNumberColumn", true)
            .containsEntry("today", LocalDate.now(clock))
            .containsEntry("from", requestStartDate)
            .containsEntry("to", requestEndDate)
            .containsEntry("sortSelect", expectedPersonSortSelect())
            .containsEntry("period", new FilterPeriod(requestStartDate, requestEndDate))
            .extractingByKey("statisticsPagination")
            .extracting("page")
            .extracting("content", as(InstanceOfAssertFactories.LIST))
            .contains(new SickDaysOverviewDto(1L, "", "0000001337", "FirstName one", "LastName one", "FirstName one LastName one", "FO", BigDecimal.valueOf(15), BigDecimal.valueOf(6), ZERO, ZERO, null))
            .contains(new SickDaysOverviewDto(2L, "", "0000000042", "FirstName two", "LastName two", "FirstName two LastName two", "FT", ZERO, ZERO, BigDecimal.valueOf(19), BigDecimal.valueOf(5), null))
            .contains(new SickDaysOverviewDto(3L, "", "0000000021", "FirstName three", "LastName three", "FirstName three LastName three", "FT", ZERO, ZERO, ZERO, ZERO, null));
    }

    @Test
    void ensureSickNotesAreFetchedWithCorrectFilterQuery() {

        final Person office = new Person();
        office.setId(1L);
        office.setPermissions(List.of(USER, OFFICE));
        when(personService.getSignedInUser()).thenReturn(office);

        final int year = Year.now(clock).getValue();
        final LocalDate startDate = ZonedDateTime.now(clock).withYear(year).with(firstDayOfYear()).toLocalDate();
        final LocalDate endDate = ZonedDateTime.now(clock).withYear(year).with(lastDayOfYear()).toLocalDate();

        final PageableSearchQuery pageableSearchQuery =
            new PageableSearchQuery(PageRequest.of(1, 50, Sort.by(ASC, "person.firstName")), "");

        when(sickDaysStatisticsService.getAll(office, startDate, endDate, pageableSearchQuery))
            .thenReturn(new PageImpl<>(List.of()));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .param("from", "01.01." + year)
            .param("to", "31.12." + year)
            .param("page", "1")
            .param("size", "50")
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .hasViewName("sicknote/sick_days")
            .model()
            .containsEntry("from", startDate)
            .containsEntry("to", endDate)
            .containsEntry("period", new FilterPeriod(startDate, endDate))
            .containsEntry("sortSelect", expectedPersonSortSelect());
    }

    @Test
    void sickNotesWithoutPersonnelNumberColumn() {

        final Locale locale = Locale.GERMAN;

        final Person signedInUser = new Person();
        signedInUser.setId(1L);
        signedInUser.setPermissions(List.of(USER));
        when(personService.getSignedInUser()).thenReturn(signedInUser);

        final LocalDate requestStartDate = LocalDate.of(2019, FEBRUARY, 11);
        final LocalDate requestEndDate = LocalDate.of(2019, APRIL, 15);

        final PageableSearchQuery pageableSearchQuery =
            new PageableSearchQuery(PageRequest.of(2, 50, Sort.by(ASC, "person.firstName")), "");

        final SickDaysDetailedStatistics statistics = new SickDaysDetailedStatistics("", signedInUser, List.of(), List.of());
        when(sickDaysStatisticsService.getAll(signedInUser, requestStartDate, requestEndDate, pageableSearchQuery))
            .thenReturn(new PageImpl<>(List.of(statistics)));

        when(dateFormatAware.parse(requestStartDate.toString(), locale)).thenReturn(Optional.of(requestStartDate));
        when(dateFormatAware.parse(requestEndDate.toString(), locale)).thenReturn(Optional.of(requestEndDate));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .locale(locale)
            .param("from", requestStartDate.toString())
            .param("to", requestEndDate.toString())
            .param("page", "2")
            .param("size", "50")
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .hasViewName("sicknote/sick_days")
            .model()
            .containsEntry("showPersonnelNumberColumn", false);
    }

    @Test
    void ensureBemFilterIsOfferedToOffice() {

        final Person office = new Person();
        office.setId(1L);
        office.setPermissions(List.of(USER, OFFICE));
        when(personService.getSignedInUser()).thenReturn(office);
        when(sickDaysStatisticsService.getAll(eq(office), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        final MvcTestResult result = mockmvc().get().uri("/web/sickdays").exchange();

        assertThat(result)
            .hasStatusOk()
            .model()
            .containsEntry("bem", false)
            .containsEntry("bemFilterAllowed", true);
    }

    @Test
    void ensureBemFilterWithoutPeriodStartsWithTheLastTwelveMonths() {

        final Person office = new Person();
        office.setId(1L);
        office.setPermissions(List.of(USER, OFFICE));
        when(personService.getSignedInUser()).thenReturn(office);

        // twelve months, today included
        final LocalDate today = LocalDate.now(clock);
        final LocalDate twelveMonthsAgo = today.minusYears(1).plusDays(1);
        when(sickDaysStatisticsService.getAllBemEligible(eq(office), eq(twelveMonthsAgo), eq(today), any())).thenReturn(new PageImpl<>(List.of()));

        final MvcTestResult result = mockmvc().get().uri("/web/sickdays").param("bem", "true").exchange();

        assertThat(result)
            .hasStatusOk()
            .model()
            .containsEntry("period", new FilterPeriod(twelveMonthsAgo, today))
            .containsEntry("bemPeriodHint", null);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"BOSS", "DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY", "SICK_NOTE_VIEW"})
    void ensureBemFilterIsNotOfferedToPersonsWithoutOfficeRole(Role role) {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER, SICK_NOTE_VIEW, role));
        when(personService.getSignedInUser()).thenReturn(person);
        when(sickDaysStatisticsService.getAll(eq(person), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        final MvcTestResult result = mockmvc().get().uri("/web/sickdays").exchange();

        assertThat(result)
            .hasStatusOk()
            .model()
            .containsEntry("bemFilterAllowed", false);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"BOSS", "DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY", "SICK_NOTE_VIEW"})
    void ensureBemFilterIsForbiddenForPersonsWithoutOfficeRole(Role role) {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER, SICK_NOTE_VIEW, role));
        when(personService.getSignedInUser()).thenReturn(person);

        final MvcTestResult result = mockmvc().get().uri("/web/sickdays").param("bem", "true").exchange();

        assertThat(result).hasFailed().failure().hasCauseInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(sickDaysStatisticsService);
    }

    @Test
    void ensureBemFilterShowsEligiblePersonsWithReasonAndSince() {

        final Locale locale = Locale.GERMAN;

        final Person office = new Person();
        office.setId(1L);
        office.setPermissions(List.of(USER, OFFICE));
        when(personService.getSignedInUser()).thenReturn(office);

        final Person person = new Person();
        person.setId(2L);
        person.setFirstName("Anna");
        person.setLastName("Doe");

        final LocalDate requestStartDate = LocalDate.of(2018, DECEMBER, 2);
        final LocalDate requestEndDate = LocalDate.of(2019, DECEMBER, 1);
        when(dateFormatAware.parse(requestStartDate.toString(), locale)).thenReturn(Optional.of(requestStartDate));
        when(dateFormatAware.parse(requestEndDate.toString(), locale)).thenReturn(Optional.of(requestEndDate));

        final BemEligibility bemEligibility = new BemEligibility(43, LocalDate.of(2019, APRIL, 13), new BigDecimal("6.142857"), LocalDate.of(2019, APRIL, 12));
        final SickDaysDetailedStatistics statistics = new SickDaysDetailedStatistics("", person, List.of(), List.of(), bemEligibility);

        final PageableSearchQuery pageableSearchQuery = new PageableSearchQuery(PageRequest.of(2, 50, Sort.by(ASC, "person.firstName")), "");
        when(sickDaysStatisticsService.getAllBemEligible(office, requestStartDate, requestEndDate, pageableSearchQuery))
            .thenReturn(new PageImpl<>(List.of(statistics)));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .locale(locale)
            .param("bem", "true")
            .param("from", requestStartDate.toString())
            .param("to", requestEndDate.toString())
            .param("page", "2")
            .param("size", "50")
            .exchange();

        final SickDaysOverviewDto.BemEligibilityDto expectedBemEligibility =
            new SickDaysOverviewDto.BemEligibilityDto(LocalDate.of(2019, APRIL, 12), 43L, new BigDecimal("6.1"));

        assertThat(result)
            .hasStatusOk()
            .model()
            .containsEntry("bem", true)
            .containsEntry("bemPeriodHint", "sicknotes.daysOverview.bem.periodNotTheLastTwelveMonths")
            .extractingByKey("statisticsPagination")
            .extracting("page")
            .extracting("content", as(InstanceOfAssertFactories.LIST))
            .containsExactly(new SickDaysOverviewDto(2L, "", "", "Anna", "Doe", "Anna Doe", "AD", ZERO, ZERO, ZERO, ZERO, expectedBemEligibility));
    }

    @Test
    void ensureBemFilterHintsAtAPeriodLongerThanAYear() {

        final Locale locale = Locale.GERMAN;

        final Person office = new Person();
        office.setId(1L);
        office.setPermissions(List.of(USER, OFFICE));
        when(personService.getSignedInUser()).thenReturn(office);

        final LocalDate requestStartDate = LocalDate.of(2018, DECEMBER, 1);
        final LocalDate requestEndDate = LocalDate.of(2019, DECEMBER, 1);
        when(dateFormatAware.parse(requestStartDate.toString(), locale)).thenReturn(Optional.of(requestStartDate));
        when(dateFormatAware.parse(requestEndDate.toString(), locale)).thenReturn(Optional.of(requestEndDate));
        when(sickDaysStatisticsService.getAllBemEligible(eq(office), eq(requestStartDate), eq(requestEndDate), any())).thenReturn(new PageImpl<>(List.of()));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .locale(locale)
            .param("bem", "true")
            .param("from", requestStartDate.toString())
            .param("to", requestEndDate.toString())
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .model()
            .containsEntry("bemPeriodHint", "sicknotes.daysOverview.bem.periodLongerThanAYear");
    }

    @Test
    void ensureBemFilterHintsAtAPeriodOtherThanTheLastTwelveMonths() {

        final Locale locale = Locale.GERMAN;

        final Person office = new Person();
        office.setId(1L);
        office.setPermissions(List.of(USER, OFFICE));
        when(personService.getSignedInUser()).thenReturn(office);

        // six months up to today
        final LocalDate today = LocalDate.now(clock);
        final LocalDate requestStartDate = today.minusMonths(6);
        when(dateFormatAware.parse(requestStartDate.toString(), locale)).thenReturn(Optional.of(requestStartDate));
        when(dateFormatAware.parse(today.toString(), locale)).thenReturn(Optional.of(today));
        when(sickDaysStatisticsService.getAllBemEligible(eq(office), eq(requestStartDate), eq(today), any())).thenReturn(new PageImpl<>(List.of()));

        final MvcTestResult result = mockmvc().get()
            .uri("/web/sickdays")
            .locale(locale)
            .param("bem", "true")
            .param("from", requestStartDate.toString())
            .param("to", today.toString())
            .exchange();

        assertThat(result)
            .hasStatusOk()
            .model()
            .containsEntry("bemPeriodHint", "sicknotes.daysOverview.bem.periodNotTheLastTwelveMonths");
    }

    private Pageable defaultSickDaysPageable() {
        return PageRequest.of(0, 20, Sort.by(ASC, "person.firstName"));
    }

    private HtmlSelectDto expectedPersonSortSelect() {
        return new HtmlSelectDto(List.of(
            new HtmlOptgroupDto("sicknotes.sort.optgroup.person.label", List.of(
                new HtmlOptionDto("sicknotes.statistics.sort.firstName.asc", "person.firstName,asc", true),
                new HtmlOptionDto("sicknotes.statistics.sort.firstName.desc", "person.firstName,desc", false),
                new HtmlOptionDto("sicknotes.statistics.sort.lastName.asc", "person.lastName,asc", false),
                new HtmlOptionDto("sicknotes.statistics.sort.lastName.desc", "person.lastName,desc", false)
            )),
            new HtmlOptgroupDto("sicknotes.sort.optgroup.statistics.label", List.of(
                new HtmlOptionDto("sicknotes.statistics.sort.sickDays.asc", "sickDays,asc", false),
                new HtmlOptionDto("sicknotes.statistics.sort.sickDays.desc", "sickDays,desc", false),
                new HtmlOptionDto("sicknotes.statistics.sort.childSickDays.asc", "childSickDays,asc", false),
                new HtmlOptionDto("sicknotes.statistics.sort.childSickDays.desc", "childSickDays,desc", false)
            ))
        ));
    }

    private static int clockYear() {
        return Year.now(clock).getValue();
    }

    private MockMvcTester mockmvc() {
        return MockMvcTester.of(List.of(sut),
            mockMvcBuilder ->
                mockMvcBuilder.setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                    .build()
        );
    }
}
