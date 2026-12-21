package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.validation.BindingResult;
import org.springframework.web.servlet.FlashMap;
import org.synyx.urlaubsverwaltung.application.vacationtype.ProvidedVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.blackoutperiod.BlackoutPeriodService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureExclusion;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.ExceptionLink;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.Impact;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.YearSummary;
import java.math.BigDecimal;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.search.PersonSearchUiFragmentSupplier;
import org.synyx.urlaubsverwaltung.search.PersonSuggestionUrlStrategy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.JULY;
import static java.time.Month.NOVEMBER;
import static java.time.Month.OCTOBER;
import static java.util.Locale.ENGLISH;
import static java.util.Locale.GERMAN;
import static java.util.Locale.forLanguageTag;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.OTHER;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

@ExtendWith(MockitoExtension.class)
class CompanyClosureViewControllerTest {

    private static final CompanyClosurePeriod CHRISTMAS_EVE = CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24));
    private static final CompanyClosurePeriod NEW_YEARS_EVE = CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31));
    private static final CompanyClosurePeriod BETWEEN_THE_YEARS = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30));
    private static final LocalDate TODAY = LocalDate.of(2026, NOVEMBER, 6);
    private static final Locale GERMAN_AUSTRIA = forLanguageTag("de-AT");
    private static final Locale GREEK = forLanguageTag("el");
    private static final Person SIGNED_IN_USER = new Person("office", "Muster", "Marlene", "muster@example.org");

    private CompanyClosureViewController sut;

    @Mock
    private CompanyClosureService companyClosureService;
    @Mock
    private CompanyClosureApplicationService companyClosureApplicationService;
    @Mock
    private BlackoutPeriodService blackoutPeriodService;
    @Mock
    private VacationTypeService vacationTypeService;
    @Mock
    private PersonService personService;
    @Mock
    private PersonSuggestionUrlStrategy defaultPersonSuggestionUrlStrategy;
    @Mock
    private PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier;

    @BeforeEach
    void setUp() {
        final Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"));
        sut = new CompanyClosureViewController(companyClosureService, new CompanyClosureFormValidator(companyClosureService, blackoutPeriodService, vacationTypeService, clock),
            companyClosureApplicationService, personService, vacationTypeService, defaultPersonSuggestionUrlStrategy, personSearchUiFragmentSupplier, messageSource(), clock);
    }

    @Test
    void personSearch() {
        assertThat(sut.personSuggestionUrlStrategy()).isSameAs(defaultPersonSuggestionUrlStrategy);
        assertThat(sut.personSearchUiFragmentSupplier()).isSameAs(personSearchUiFragmentSupplier);
    }

    @Test
    void listShowsTimelineFromTheCurrentYearToTheNextAndTheClosuresToChoose() throws Exception {
        final List<CompanyClosureVersion> christmasEveVersions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2026, JANUARY, 1)));
        final List<CompanyClosureVersion> newYearsEveVersions = List.of(new CompanyClosureVersion(NEW_YEARS_EVE, NOON, null));
        final List<CompanyClosureEntry> entries = List.of(
            new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), christmasEveVersions),
            new CompanyClosureEntry(2L, locale -> "Silvester", Map.of(), newYearsEveVersions));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(entries);

        final MvcResult result = perform(get("/web/company-closure"))
            .andExpect(view().name("companyclosure/company_closure_list"))
            .andExpect(model().attribute("closureFilters", List.of(new CompanyClosureFilterDto(1L, "Heiligabend"), new CompanyClosureFilterDto(2L, "Silvester"))))
            .andExpect(model().attribute("yearRange", List.of()))
            .andExpect(model().attribute("earlierYearRange", List.of(2025, 2027)))
            .andExpect(model().attribute("earlierYear", "2025"))
            .andReturn();

        assertThat(result.getModelAndView().getModel()).containsEntry("selectedClosureId", null);
        final List<CompanyClosureTimelineYear> timeline = timelineOf(result);
        assertThat(timeline).extracting(CompanyClosureTimelineYear::year).containsExactly(2027, 2026);
        // the change of 1 January 2026 is the first one of this year, the timeline ends with it
        assertThat(timeline.get(1).entries().getLast()).isInstanceOf(CompanyClosureTimelineEntry.Changes.class);
    }

    @Test
    void listNarrowsTheTimelineToOneClosureAndShowsTheGivenYears() throws Exception {
        final List<CompanyClosureEntry> entries = List.of(
            new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null))),
            new CompanyClosureEntry(2L, locale -> "Silvester", Map.of(), List.of(new CompanyClosureVersion(NEW_YEARS_EVE, NOON, null))));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(entries);

        final MvcResult result = perform(get("/web/company-closure").param("closure", "2").param("year", "2025", "2027"))
            .andExpect(model().attribute("selectedClosureId", 2L))
            .andExpect(model().attribute("yearRange", List.of(2025, 2027)))
            .andExpect(model().attribute("earlierYearRange", List.of(2024, 2027)))
            .andExpect(model().attribute("earlierYear", "2024"))
            .andReturn();

        final List<CompanyClosureTimelineYear> timeline = timelineOf(result);
        assertThat(timeline).extracting(CompanyClosureTimelineYear::year).containsExactly(2027, 2026, 2025);
        assertThat(timeline)
            .flatExtracting(CompanyClosureTimelineYear::entries)
            .filteredOn(CompanyClosureTimelineEntry.Occurrence.class::isInstance)
            .extracting(entry -> ((CompanyClosureTimelineEntry.Occurrence) entry).name())
            .containsOnly("Silvester");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027,2024", "2024,2026,2027", "2025,2027,2024"})
    void listShowsAllYearsFromTheEarliestToTheLatestGivenOne(String years) throws Exception {
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions)));

        final MvcResult result = perform(get("/web/company-closure").param("year", years))
            .andExpect(model().attribute("yearRange", List.of(2024, 2027)))
            .andReturn();

        assertThat(timelineOf(result)).extracting(CompanyClosureTimelineYear::year).containsExactly(2027, 2026, 2025, 2024);
    }

    @Test
    void listShowsTenYearsAtMostFromTheEarliestGivenOne() throws Exception {
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions)));

        final MvcResult result = perform(get("/web/company-closure").param("year", "2000", "2027"))
            .andExpect(model().attribute("yearRange", List.of(2000, 2009)))
            // one year earlier the range ends one year earlier as well
            .andExpect(model().attribute("earlierYearRange", List.of(1999, 2008)))
            .andReturn();

        assertThat(timelineOf(result)).extracting(CompanyClosureTimelineYear::year).containsExactly(2009, 2008, 2007, 2006, 2005, 2004, 2003, 2002, 2001, 2000);
    }

    @Test
    void listLinksTheEarlierYearWithinTenYears() throws Exception {
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions)));

        perform(get("/web/company-closure").param("year", "2018", "2027"))
            .andExpect(model().attribute("yearRange", List.of(2018, 2027)))
            .andExpect(model().attribute("earlierYearRange", List.of(2017, 2026)));
    }

    @Test
    void listRendersTheTimelineFrameAloneForATurboFrameRequest() throws Exception {
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions)));

        perform(get("/web/company-closure").param("year", "2025", "2026").header("Turbo-Frame", "frame-company-closure-timeline"))
            .andExpect(view().name("companyclosure/company_closure_list::#frame-company-closure-timeline"))
            .andExpect(model().attribute("yearRange", List.of(2025, 2026)));
    }

    @Test
    void listRendersTheWholePageForAnotherTurboFrame() throws Exception {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of());

        perform(get("/web/company-closure").header("Turbo-Frame", "frame-persons-suggestions"))
            .andExpect(view().name("companyclosure/company_closure_list"));
    }

    @Test
    void listShowsTheGivenYearAlone() throws Exception {
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions)));

        final MvcResult result = perform(get("/web/company-closure").param("year", "2020")).andReturn();

        assertThat(timelineOf(result)).extracting(CompanyClosureTimelineYear::year).containsExactly(2020);
    }

    @Test
    void listShowsTheYearsUntilTheLatestChange() throws Exception {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, LocalDate.of(2029, JANUARY, 1)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions)));

        final MvcResult result = perform(get("/web/company-closure")).andReturn();

        assertThat(timelineOf(result)).extracting(CompanyClosureTimelineYear::year).containsExactly(2029, 2028, 2027, 2026);
    }

    @Test
    void listShowsTheAbsenceTypeOfTheDays() throws Exception {
        final StaticMessageSource labels = new StaticMessageSource();
        labels.addMessage("application.data.vacationType.companyvacation", GERMAN, "Betriebsurlaub");
        final VacationType<?> companyVacation = ProvidedVacationType.builder(labels).id(42L).messageKey("application.data.vacationType.companyvacation").build();
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(companyVacation));
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null, 42L));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions)));

        final MvcResult result = perform(get("/web/company-closure").locale(GERMAN)).andReturn();

        assertThat(timelineOf(result))
            .flatExtracting(CompanyClosureTimelineYear::entries)
            .filteredOn(CompanyClosureTimelineEntry.Occurrence.class::isInstance)
            .extracting(entry -> ((CompanyClosureTimelineEntry.Occurrence) entry).vacationTypeLabel())
            .containsOnly("Betriebsurlaub");
    }

    @SuppressWarnings("unchecked")
    private static List<CompanyClosureTimelineYear> timelineOf(MvcResult result) {
        return (List<CompanyClosureTimelineYear>) result.getModelAndView().getModel().get("timeline");
    }

    @Test
    void newFormOffersHolidayTypesWithCompanyVacationFirst() throws Exception {
        final VacationType<?> holiday = ProvidedVacationType.builder(messageSource()).id(1L).category(HOLIDAY).messageKey("application.data.vacationType.holiday").build();
        final VacationType<?> companyVacation = ProvidedVacationType.builder(messageSource()).id(2L).category(HOLIDAY).messageKey("application.data.vacationType.companyvacation").build();
        final VacationType<?> unpaid = ProvidedVacationType.builder(messageSource()).id(3L).category(OTHER).messageKey("application.data.vacationType.unpaidleave").build();
        when(vacationTypeService.getActiveVacationTypes()).thenReturn(List.of(holiday, unpaid, companyVacation));

        perform(get("/web/company-closure/new"))
            .andExpect(model().attribute("vacationTypes", List.of(companyVacation, holiday)));
    }

    @Test
    void newFormPrefillsFullDayAndToday() throws Exception {
        final MvcResult result = perform(get("/web/company-closure/new").locale(GERMAN))
            .andExpect(view().name("companyclosure/company_closure_form"))
            .andExpect(model().attribute("minValidFrom", LocalDate.of(2026, JANUARY, 1)))
            .andExpect(model().attribute("dayLengths", List.of(FULL, MORNING, NOON, ZERO)))
            .andReturn();

        final CompanyClosureFormDto form = (CompanyClosureFormDto) result.getModelAndView().getModel().get("companyClosure");
        assertThat(form.getNames()).containsExactly(
            new CompanyClosureNameFormDto(GERMAN, ""),
            new CompanyClosureNameFormDto(GERMAN_AUSTRIA, ""),
            new CompanyClosureNameFormDto(ENGLISH, ""),
            new CompanyClosureNameFormDto(GREEK, ""));
        final Map<Locale, String> expectedNamePlaceholders = Map.of(
            GERMAN, "Leer: „Betriebsruhe“",
            GERMAN_AUSTRIA, "Leer: „Betriebsruhe“",
            ENGLISH, "Leer: „Company closure“",
            GREEK, "Leer: „Αργία επιχείρησης“");
        assertThat(result.getModelAndView().getModel()).containsEntry("namePlaceholders", expectedNamePlaceholders);
        assertThat(form.getDayLength()).isEqualTo(FULL);
        assertThat(form.getValidFrom()).isEqualTo(TODAY);
        assertThat(result.getModelAndView().getModel().get("companyClosureId")).isNull();
    }

    @Test
    void editFormAlsoOffersTheStoredTypesThatAreInactiveOrNoLongerHoliday() throws Exception {
        final VacationType<?> holiday = ProvidedVacationType.builder(messageSource()).id(1L).category(HOLIDAY).messageKey("application.data.vacationType.holiday").build();
        final VacationType<?> noLongerHoliday = ProvidedVacationType.builder(messageSource()).id(3L).category(OTHER).messageKey("application.data.vacationType.unpaidleave").build();
        final VacationType<?> inactive = ProvidedVacationType.builder(messageSource()).id(4L).category(HOLIDAY).active(false).messageKey("application.data.vacationType.companyvacation").build();
        when(vacationTypeService.getActiveVacationTypes()).thenReturn(List.of(holiday, noLongerHoliday));
        when(vacationTypeService.getById(3L)).thenReturn(Optional.of(noLongerHoliday));
        when(vacationTypeService.getById(4L)).thenReturn(Optional.of(inactive));
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2026, JANUARY, 1), 3L),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1), 4L),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2028, JANUARY, 1), 1L));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions)));

        perform(get("/web/company-closure/1/edit"))
            .andExpect(model().attribute("vacationTypes", List.of(holiday, noLongerHoliday, inactive)));
    }

    @Test
    void editPageShowsSummaries() throws Exception {
        final CompanyClosureEntry christmasEve = new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(),
            List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve));
        final List<YearSummary> summaries = List.of(new YearSummary(2026, 3, List.of(new ExceptionLink("Marlene Muster", 7L))));
        when(companyClosureApplicationService.summaries(1L)).thenReturn(summaries);

        perform(get("/web/company-closure/1/edit"))
            .andExpect(model().attribute("summaries", summaries));
    }

    @Test
    void editShowsTheLastDayOfVersionsReplacedByToday() throws Exception {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2026, JANUARY, 1)),
            new CompanyClosureVersion(CHRISTMAS_EVE, MORNING, LocalDate.of(2026, OCTOBER, 6)),
            new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, LocalDate.of(2027, JANUARY, 1)));
        final CompanyClosureEntry christmasEve = new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve));

        // the version of October applies today, the one of 2027 is planned
        perform(get("/web/company-closure/1/edit"))
            .andExpect(model().attribute("pastValidUntil", Map.of(LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, OCTOBER, 5))));
    }

    @Test
    void editPrefillsNamesAndVersionsOfTheCurrentYearOrLater() throws Exception {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2026, JANUARY, 1)),
            new CompanyClosureVersion(CHRISTMAS_EVE, MORNING, LocalDate.of(2027, JANUARY, 1)),
            new CompanyClosureVersion(BETWEEN_THE_YEARS, ZERO, LocalDate.of(2028, JANUARY, 1)));
        final CompanyClosureEntry christmasEve = new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve));

        final MvcResult result = perform(get("/web/company-closure/1/edit"))
            .andExpect(view().name("companyclosure/company_closure_form"))
            .andExpect(model().attribute("companyClosureId", 1L))
            .andExpect(model().attribute("companyClosureName", "Christmas Eve"))
            .andExpect(model().attribute("minValidFrom", LocalDate.of(2026, JANUARY, 1)))
            .andExpect(model().attribute("today", TODAY))
            .andExpect(model().attribute("dayLengths", List.of(FULL, MORNING, NOON, ZERO)))
            .andReturn();

        // only the versions before the current year are shown read only
        assertThat(result.getModelAndView().getModel()).containsEntry("olderVersions", List.of(new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null)));
        assertThat(result.getModelAndView().getModel()).containsEntry("currentVersion", versions.get(1));
        // the timeline places the versions of the form, the latest first like the form keeps them
        assertThat(result.getModelAndView().getModel()).containsEntry("versionIndexByValidFrom", Map.of(
            LocalDate.of(2028, JANUARY, 1), 0,
            LocalDate.of(2027, JANUARY, 1), 1,
            LocalDate.of(2026, JANUARY, 1), 2));
        assertThat(timelineOf(result))
            .flatExtracting(CompanyClosureTimelineYear::entries)
            .filteredOn(CompanyClosureTimelineEntry.Version.class::isInstance)
            .containsExactly(
                new CompanyClosureTimelineEntry.Version(LocalDate.of(2028, JANUARY, 1)),
                new CompanyClosureTimelineEntry.Version(LocalDate.of(2027, JANUARY, 1)),
                new CompanyClosureTimelineEntry.Version(LocalDate.of(2026, JANUARY, 1)));

        final CompanyClosureFormDto form = (CompanyClosureFormDto) result.getModelAndView().getModel().get("companyClosure");
        assertThat(form.getNames()).containsExactly(
            new CompanyClosureNameFormDto(GERMAN, "Heiligabend"),
            new CompanyClosureNameFormDto(GERMAN_AUSTRIA, "Heiligabend"),
            new CompanyClosureNameFormDto(ENGLISH, "Christmas Eve"),
            new CompanyClosureNameFormDto(GREEK, "Παραμονή Χριστουγέννων"));
        // the new version starts with period and day length valid today, without "valid from"
        assertThat(form.getPeriod().toPeriod()).isEqualTo(CHRISTMAS_EVE);
        assertThat(form.getDayLength()).isEqualTo(FULL);
        assertThat(form.getValidFrom()).isNull();
        // the versions of the current year or later can be changed, also the one that has started, the latest first
        assertThat(form.getVersions()).satisfiesExactly(
            version -> assertThat(version).usingRecursiveComparison().isEqualTo(new CompanyClosureVersionFormDto(versions.get(3))),
            version -> assertThat(version).usingRecursiveComparison().isEqualTo(new CompanyClosureVersionFormDto(versions.get(2))),
            version -> assertThat(version).usingRecursiveComparison().isEqualTo(new CompanyClosureVersionFormDto(versions.get(1))));
    }

    @Test
    void editPrefillsNamesGivenByUserAndLeavesOtherLanguagesEmpty() throws Exception {
        final Map<Locale, String> names = Map.of(GERMAN, "Weihnachtsruhe", ENGLISH, "Christmas break");
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null));
        final CompanyClosureEntry christmasEve = new CompanyClosureEntry(1L, locale -> "Weihnachtsruhe", names, versions);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve));

        final MvcResult result = perform(get("/web/company-closure/1/edit")).andReturn();

        final CompanyClosureFormDto form = (CompanyClosureFormDto) result.getModelAndView().getModel().get("companyClosure");
        assertThat(form.getNames()).containsExactly(
            new CompanyClosureNameFormDto(GERMAN, "Weihnachtsruhe"),
            new CompanyClosureNameFormDto(GERMAN_AUSTRIA, ""),
            new CompanyClosureNameFormDto(ENGLISH, "Christmas break"),
            new CompanyClosureNameFormDto(GREEK, ""));
    }

    @Test
    void savesWithChosenValidFrom() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "Weihnachten", "", "Christmas", ""), "", CHRISTMAS_EVE)
            .param("dayLength", "ZERO")
            .param("validFrom", "01.12.2026"))
            .andExpect(redirectedUrl("/web/company-closure"))
            .andExpect(flash().attribute("updatedCompanyClosureName", "Christmas"));

        final CompanyClosureVersion newVersion = new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, LocalDate.of(2026, DECEMBER, 1));
        verify(companyClosureService).updateCompanyClosure(1L, Map.of(), newVersion, Map.of(GERMAN, "Weihnachten", ENGLISH, "Christmas"), Set.of(), SIGNED_IN_USER);
    }

    @Test
    void rejectsNewVersionAtTheDateOfAStartedVersion() throws Exception {
        givenChristmasEve();

        final MvcResult rejected = perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "Heiligabend", "", "", ""), "", CHRISTMAS_EVE)
            .param("dayLength", "ZERO")
            .param("validFrom", "01.01.2026"))
            .andExpect(redirectedUrl("/web/company-closure/1/edit"))
            .andReturn();

        final BindingResult errors = (BindingResult) rejected.getFlashMap().get(BindingResult.MODEL_KEY_PREFIX + "companyClosure");
        assertThat(errors.getFieldError("validFrom").getCode()).isEqualTo("company-closure.error.validFrom.duplicate");
        verify(companyClosureService, never()).updateCompanyClosure(any(), any(), any(), any(), any(), any());
    }

    @Test
    void savesChangedPlannedVersionWithoutNewVersion() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, MORNING, LocalDate.of(2027, JANUARY, 1)));
        final CompanyClosureEntry christmasEve = new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve));

        final MockHttpServletRequestBuilder request = withNames(post("/web/company-closure/1/edit"), "Heiligabend", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων");
        perform(withPeriod(withPeriod(request, "", CHRISTMAS_EVE), "versions[0].", BETWEEN_THE_YEARS)
            .param("dayLength", "NOON")
            .param("versions[0].originalValidFrom", "2027-01-01")
            .param("versions[0].dayLength", "FULL")
            .param("versions[0].validFrom", "01.07.2027"))
            .andExpect(redirectedUrl("/web/company-closure"));

        final Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom = Map.of(LocalDate.of(2027, JANUARY, 1), new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, LocalDate.of(2027, JULY, 1)));
        verify(companyClosureService).updateCompanyClosure(1L, changesByOldValidFrom, null, null, Set.of(), SIGNED_IN_USER);
    }

    @Test
    void editPrefillsTheTypeValidToday() throws Exception {
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null, 42L));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions)));

        final MvcResult result = perform(get("/web/company-closure/1/edit")).andReturn();

        final CompanyClosureFormDto form = (CompanyClosureFormDto) result.getModelAndView().getModel().get("companyClosure");
        assertThat(form.getVacationTypeId()).isEqualTo(42L);
    }

    @Test
    void savesChangedTypeAsNewVersion() throws Exception {
        givenHolidayType(43L);
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null, 42L));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions)));

        perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "Heiligabend", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων"), "", CHRISTMAS_EVE)
            .param("dayLength", "FULL")
            .param("vacationTypeId", "43")
            .param("validFrom", "01.01.2027"))
            .andExpect(redirectedUrl("/web/company-closure"));

        final CompanyClosureVersion newVersion = new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1), 43L);
        verify(companyClosureService).updateCompanyClosure(1L, Map.of(), newVersion, null, Set.of(), SIGNED_IN_USER);
    }

    @Test
    void savesChangedTypeOfPlannedVersion() throws Exception {
        givenHolidayType(42L);
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1), 41L));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions)));

        final MockHttpServletRequestBuilder request = withNames(post("/web/company-closure/1/edit"), "Heiligabend", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων");
        perform(withPeriod(withPeriod(request, "", CHRISTMAS_EVE), "versions[0].", CHRISTMAS_EVE)
            .param("dayLength", "NOON")
            .param("versions[0].originalValidFrom", "2027-01-01")
            .param("versions[0].dayLength", "FULL")
            .param("versions[0].vacationTypeId", "42")
            .param("versions[0].validFrom", "01.01.2027"))
            .andExpect(redirectedUrl("/web/company-closure"));

        final Map<LocalDate, CompanyClosureVersion> changes = Map.of(LocalDate.of(2027, JANUARY, 1), new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1), 42L));
        verify(companyClosureService).updateCompanyClosure(1L, changes, null, null, Set.of(), SIGNED_IN_USER);
    }

    private void givenHolidayType(Long id) {
        final VacationType<?> holiday = ProvidedVacationType.builder(messageSource()).id(id).category(HOLIDAY).build();
        when(vacationTypeService.getById(id)).thenReturn(Optional.of(holiday));
    }

    @Test
    void savesWithoutRenamingWhenNameIsUnchanged() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "Heiligabend", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων"), "", CHRISTMAS_EVE)
            .param("dayLength", "ZERO")
            .param("validFrom", "2026-11-06"))
            .andExpect(redirectedUrl("/web/company-closure"))
            .andExpect(flash().attribute("updatedCompanyClosureName", "Christmas Eve"));

        verify(companyClosureService).updateCompanyClosure(1L, Map.of(), new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, TODAY), null, Set.of(), SIGNED_IN_USER);
    }

    @Test
    void trimsNameBeforeSaving() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "  Weihnachten ", " ", "", ""), "", CHRISTMAS_EVE)
            .param("dayLength", "FULL")
            .param("validFrom", "2026-11-06"))
            .andExpect(redirectedUrl("/web/company-closure"))
            .andExpect(flash().attribute("updatedCompanyClosureName", "Weihnachten"));

        verify(companyClosureService).updateCompanyClosure(1L, Map.of(), new CompanyClosureVersion(CHRISTMAS_EVE, FULL, TODAY), Map.of(GERMAN, "Weihnachten"), Set.of(), SIGNED_IN_USER);
    }

    @Test
    void savesNewVersionWithChangedPeriod() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "Heiligabend", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων"), "", BETWEEN_THE_YEARS)
            .param("dayLength", "FULL")
            .param("validFrom", "01.01.2027"))
            .andExpect(redirectedUrl("/web/company-closure"));

        final CompanyClosureVersion newVersion = new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, LocalDate.of(2027, JANUARY, 1));
        verify(companyClosureService).updateCompanyClosure(1L, Map.of(), newVersion, null, Set.of(), SIGNED_IN_USER);
    }

    @Test
    void updateWithoutTypeBeforeAndAfterSyncsNothing() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "Weihnachten", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων"), "", CHRISTMAS_EVE)
            .param("dayLength", "FULL")
            .param("validFrom", ""))
            .andExpect(redirectedUrl("/web/company-closure"));

        verify(companyClosureApplicationService, never()).syncEntry(any(), any(), any());
    }

    @Test
    void updateGivingAVersionATypeSyncsFromFirstOfJanuary() throws Exception {
        final VacationType<?> holiday = ProvidedVacationType.builder(messageSource()).id(42L).category(HOLIDAY).build();
        when(vacationTypeService.getById(42L)).thenReturn(Optional.of(holiday));
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        final List<CompanyClosureVersion> versionsBefore = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2026, JANUARY, 1)));
        final List<CompanyClosureVersion> versionsAfter = List.of(versionsBefore.getFirst(), new CompanyClosureVersion(CHRISTMAS_EVE, FULL, TODAY, 42L));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(
            List.of(new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versionsBefore)),
            List.of(new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versionsAfter)));

        perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "Heiligabend", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων"), "", CHRISTMAS_EVE)
            .param("dayLength", "FULL")
            .param("vacationTypeId", "42")
            .param("validFrom", "06.11.2026"))
            .andExpect(redirectedUrl("/web/company-closure"));

        verify(companyClosureApplicationService).syncEntry(1L, SIGNED_IN_USER, LocalDate.of(2026, JANUARY, 1));
    }

    @Test
    void editImpactListsShortEntriesApartFromTheOthers() throws Exception {
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2026, JANUARY, 1), 42L));
        final CompanyClosureEntry christmasEve = new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve));
        final Impact short2026 = new Impact(SIGNED_IN_USER, 2026, BigDecimal.ZERO, BigDecimal.ONE, false);
        final Impact enough2027 = new Impact(SIGNED_IN_USER, 2027, BigDecimal.TEN, BigDecimal.ONE, true);
        when(companyClosureApplicationService.impact(any(CompanyClosureEntry.class), eq(TODAY))).thenReturn(List.of(short2026, enough2027));

        perform(withPeriod(withNames(get("/web/company-closure/1/edit/impact"), "Weihnachten", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων"), "", CHRISTMAS_EVE)
            .param("dayLength", "FULL")
            .param("vacationTypeId", "42")
            .param("validFrom", ""))
            .andExpect(status().isOk())
            .andExpect(view().name("companyclosure/company_closure_form::impact"))
            .andExpect(model().attribute("impactMessage", "company-closure.impact.short"))
            .andExpect(model().attribute("shortPersons", 1L))
            .andExpect(model().attribute("shortImpact", List.of(CompanyClosureImpactDto.of(short2026))))
            .andExpect(model().attribute("sufficientImpact", List.of(CompanyClosureImpactDto.of(enough2027))))
            .andExpect(model().attribute("sufficientSrc", allOf(startsWith("/web/company-closure/1/edit/impact?"), endsWith("&sufficient=true"))));
    }

    @Test
    void updateOfATypedClosureSyncsFromToday() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2026, JANUARY, 1), 42L));
        final CompanyClosureEntry christmasEve = new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve));

        perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "Weihnachten", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων"), "", CHRISTMAS_EVE)
            .param("dayLength", "FULL")
            .param("vacationTypeId", "42")
            .param("validFrom", ""))
            .andExpect(redirectedUrl("/web/company-closure"));

        verify(companyClosureApplicationService).syncEntry(1L, SIGNED_IN_USER, TODAY);
    }

    @Test
    void createWithTypeSyncsFromFirstOfJanuary() throws Exception {
        final VacationType<?> holiday = ProvidedVacationType.builder(messageSource()).id(42L).category(HOLIDAY).build();
        when(vacationTypeService.getById(42L)).thenReturn(Optional.of(holiday));
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        when(companyClosureService.createCompanyClosure(any(), any(), any(), any(), any(), any(), any())).thenReturn(7L);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/new"), "Brückentag", "", "", ""), "", BETWEEN_THE_YEARS)
            .param("dayLength", "FULL")
            .param("vacationTypeId", "42")
            .param("validFrom", "06.11.2026"))
            .andExpect(redirectedUrl("/web/company-closure"));

        verify(companyClosureApplicationService).syncEntry(7L, SIGNED_IN_USER, LocalDate.of(2026, JANUARY, 1));
    }

    @Test
    void newImpactIsShownBeforeTheNamesAreEntered() throws Exception {
        final VacationType<?> holiday = ProvidedVacationType.builder(messageSource()).id(42L).category(HOLIDAY).build();
        when(vacationTypeService.getById(42L)).thenReturn(Optional.of(holiday));
        givenChristmasEve();
        final Impact enough = new Impact(SIGNED_IN_USER, 2026, BigDecimal.TEN, BigDecimal.ONE, false);
        when(companyClosureApplicationService.impact(any(CompanyClosureEntry.class), eq(LocalDate.of(2026, JANUARY, 1)))).thenReturn(List.of(enough));

        perform(withPeriod(withNames(get("/web/company-closure/new/impact"), "", "", "", ""), "", BETWEEN_THE_YEARS)
            .param("dayLength", "FULL")
            .param("vacationTypeId", "42")
            .param("validFrom", "06.11.2026"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("impactMessage", "company-closure.impact.enough"))
            .andExpect(model().attribute("shortImpact", List.of()))
            .andExpect(model().attribute("sufficientImpact", List.of(CompanyClosureImpactDto.of(enough))));
    }

    @Test
    void newImpactRendersTheEntriesWithEnoughDaysOnTheirOwnOnceTheyAreShown() throws Exception {
        final VacationType<?> holiday = ProvidedVacationType.builder(messageSource()).id(42L).category(HOLIDAY).build();
        when(vacationTypeService.getById(42L)).thenReturn(Optional.of(holiday));
        givenChristmasEve();
        final Impact enough = new Impact(SIGNED_IN_USER, 2026, BigDecimal.TEN, BigDecimal.ONE, false);
        when(companyClosureApplicationService.impact(any(CompanyClosureEntry.class), eq(LocalDate.of(2026, JANUARY, 1)))).thenReturn(List.of(enough));

        perform(withPeriod(withNames(get("/web/company-closure/new/impact"), "", "", "", ""), "", BETWEEN_THE_YEARS)
            .param("dayLength", "FULL")
            .param("vacationTypeId", "42")
            .param("validFrom", "06.11.2026")
            .param("sufficient", "true"))
            .andExpect(status().isOk())
            .andExpect(view().name("companyclosure/company_closure_form::sufficient"))
            .andExpect(model().attribute("sufficientImpact", List.of(CompanyClosureImpactDto.of(enough))))
            .andExpect(model().attributeDoesNotExist("sufficientSrc"));
    }

    @Test
    void newImpactWithoutTypeCreatesNoApplications() throws Exception {
        givenChristmasEve();

        perform(withPeriod(withNames(get("/web/company-closure/new/impact"), "Brückentag", "", "", ""), "", BETWEEN_THE_YEARS)
            .param("dayLength", "FULL")
            .param("validFrom", "06.11.2026"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("impactMessage", "company-closure.impact.noType"))
            .andExpect(model().attribute("sufficientImpact", List.of()));

        verify(companyClosureApplicationService, never()).impact(any(), any());
    }

    @Test
    void newImpactOfAnIncompleteFormIsIncomplete() throws Exception {
        perform(get("/web/company-closure/new/impact")
            .param("dayLength", "FULL")
            .param("validFrom", "06.11.2026"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("impactMessage", "company-closure.impact.incomplete"));

        verify(companyClosureApplicationService, never()).impact(any(), any());
    }

    @Test
    void createWithoutTypeSyncsNothing() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/new"), "Brückentag", "", "", ""), "", BETWEEN_THE_YEARS)
            .param("dayLength", "FULL")
            .param("validFrom", "06.11.2026"))
            .andExpect(redirectedUrl("/web/company-closure"));

        verify(companyClosureApplicationService, never()).syncEntry(any(), any(), any());
    }

    @Test
    void createsNewClosure() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/new"), "Brückentag", "Fenstertag", "Bridge day", ""), "", BETWEEN_THE_YEARS)
            .param("dayLength", "FULL")
            .param("validFrom", "06.11.2026"))
            .andExpect(redirectedUrl("/web/company-closure"))
            .andExpect(flash().attribute("createdCompanyClosureName", "Bridge day"));

        verify(companyClosureService).createCompanyClosure(BETWEEN_THE_YEARS,
            Map.of(GERMAN, "Brückentag", GERMAN_AUSTRIA, "Fenstertag", ENGLISH, "Bridge day"), FULL, TODAY, null, Set.of(), SIGNED_IN_USER);
    }

    @Test
    void createPassesExcludedPersons() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/new"), "Brückentag", "", "", ""), "", BETWEEN_THE_YEARS)
            .param("dayLength", "FULL")
            .param("validFrom", "06.11.2026")
            .param("excludedPersons", "7", "8"))
            .andExpect(redirectedUrl("/web/company-closure"));

        verify(companyClosureService).createCompanyClosure(any(), any(), any(), any(), any(), eq(Set.of(new PersonId(7L), new PersonId(8L))), eq(SIGNED_IN_USER));
    }

    @Test
    void editPrefillsTheExcludedPersonsAndOffersThemFirstAlsoIfInactive() throws Exception {
        final Person anna = person(6L, "Anna");
        final Person marlene = person(7L, "Marlene");
        final Person zoe = person(8L, "Zoe");
        zoe.setPermissions(List.of());
        final List<CompanyClosureVersion> versions = List.of(new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null));
        final List<CompanyClosureExclusion> exclusions = List.of(
            new CompanyClosureExclusion(new PersonId(8L), LocalDate.of(2026, JANUARY, 1), null),
            new CompanyClosureExclusion(new PersonId(7L), LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, JULY, 31)));
        final CompanyClosureEntry christmasEve = new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions, null, exclusions);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve));
        when(personService.getActivePersons()).thenReturn(List.of(marlene, anna));
        when(personService.getAllPersonsByIds(List.of(new PersonId(8L)))).thenReturn(List.of(zoe));

        final MvcResult result = perform(get("/web/company-closure/1/edit"))
            .andExpect(model().attribute("personsToExclude", List.of(zoe, anna, marlene)))
            .andExpect(model().attribute("hiddenExcludedPersons", List.of()))
            .andReturn();

        final CompanyClosureFormDto form = (CompanyClosureFormDto) result.getModelAndView().getModel().get("companyClosure");
        assertThat(form.getExcludedPersons()).containsExactly(8L);
    }

    @Test
    void updatePassesExcludedPersons() throws Exception {
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "Heiligabend", "Heiligabend", "Christmas Eve", "Παραμονή Χριστουγέννων"), "", CHRISTMAS_EVE)
            .param("dayLength", "FULL")
            .param("excludedPersons", "7"))
            .andExpect(redirectedUrl("/web/company-closure"));

        verify(companyClosureService).updateCompanyClosure(1L, Map.of(), null, null, Set.of(new PersonId(7L)), SIGNED_IN_USER);
    }

    @Test
    void searchRendersThePersonsWhoseNameMatchesAndKeepsTheOtherChosenOnes() throws Exception {
        final Person anna = person(6L, "Anna");
        final Person marlene = person(7L, "Marlene");
        when(personService.getActivePersons()).thenReturn(List.of(anna, marlene));
        when(personService.getAllPersonsByIds(List.of(new PersonId(6L), new PersonId(7L)))).thenReturn(List.of(anna, marlene));

        perform(post("/web/company-closure/new")
            .param("do-person-search", "")
            .param("excludedPersonQuery", "marl")
            .param("excludedPersons", "6", "7")
            .header("Turbo-Frame", "frame-company-closure-excluded-persons"))
            .andExpect(view().name("companyclosure/company_closure_form::#frame-company-closure-excluded-persons"))
            .andExpect(model().attribute("personsToExclude", List.of(marlene)))
            .andExpect(model().attribute("hiddenExcludedPersons", List.of(6L)))
            .andExpect(model().attribute("excludedPersonQuery", "marl"));

        verify(companyClosureService, never()).createCompanyClosure(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void searchOfAnExistingClosureRendersThePersons() throws Exception {
        givenChristmasEve();
        final Person marlene = person(7L, "Marlene");
        when(personService.getActivePersons()).thenReturn(List.of(marlene));

        perform(post("/web/company-closure/1/edit")
            .param("do-person-search", "")
            .param("excludedPersonQuery", "")
            .header("Turbo-Frame", "frame-company-closure-excluded-persons"))
            .andExpect(view().name("companyclosure/company_closure_form::#frame-company-closure-excluded-persons"))
            .andExpect(model().attribute("personsToExclude", List.of(marlene)));

        verify(companyClosureService, never()).updateCompanyClosure(any(), any(), any(), any(), any(), any());
    }

    @Test
    void searchWithoutTurboFrameRendersTheWholeForm() throws Exception {
        givenChristmasEve();

        perform(post("/web/company-closure/1/edit")
            .param("do-person-search", "")
            .param("excludedPersonQuery", ""))
            .andExpect(view().name("companyclosure/company_closure_form"))
            .andExpect(model().attribute("companyClosureId", 1L))
            .andExpect(model().attribute("personsToExclude", List.of()));
    }

    @Test
    void searchOfAnUnknownClosureIsNotFound() throws Exception {
        givenChristmasEve();

        perform(post("/web/company-closure/2/edit")
            .param("do-person-search", "")
            .header("Turbo-Frame", "frame-company-closure-excluded-persons"))
            .andExpect(status().isNotFound());
    }

    @Test
    void createPassesVacationType() throws Exception {
        final VacationType<?> holiday = ProvidedVacationType.builder(messageSource()).id(42L).category(HOLIDAY).build();
        when(vacationTypeService.getById(42L)).thenReturn(Optional.of(holiday));
        when(personService.getSignedInUser()).thenReturn(SIGNED_IN_USER);
        givenChristmasEve();

        perform(withPeriod(withNames(post("/web/company-closure/new"), "Brückentag", "", "", ""), "", BETWEEN_THE_YEARS)
            .param("dayLength", "FULL")
            .param("vacationTypeId", "42")
            .param("validFrom", "06.11.2026"))
            .andExpect(redirectedUrl("/web/company-closure"));

        verify(companyClosureService).createCompanyClosure(any(), any(), eq(FULL), eq(TODAY), eq(42L), any(), eq(SIGNED_IN_USER));
    }

    @Test
    void showsFormAgainOnErrors() throws Exception {
        givenChristmasEve();

        final MvcResult rejected = perform(withPeriod(withNames(post("/web/company-closure/1/edit"), "", " ", "", ""), "", CHRISTMAS_EVE)
            .param("dayLength", "NOON")
            .param("validFrom", "31.12.2025"))
            .andExpect(redirectedUrl("/web/company-closure/1/edit"))
            .andReturn();

        final MvcResult result = perform(get("/web/company-closure/1/edit").flashAttrs(storedInSession(rejected.getFlashMap())))
            .andExpect(view().name("companyclosure/company_closure_form"))
            .andExpect(model().attributeHasFieldErrors("companyClosure", "names", "validFrom"))
            .andExpect(model().attribute("companyClosureId", 1L))
            .andExpect(model().attribute("companyClosureName", "Christmas Eve"))
            .andExpect(model().attribute("minValidFrom", LocalDate.of(2026, JANUARY, 1)))
            .andExpect(model().attributeExists("namePlaceholders", "dayLengths"))
            .andReturn();

        // the form keeps the rejected input instead of the values of the closure day
        final CompanyClosureFormDto form = (CompanyClosureFormDto) result.getModelAndView().getModel().get("companyClosure");
        assertThat(form.getDayLength()).isEqualTo(NOON);
        assertThat(form.getValidFrom()).isEqualTo(LocalDate.of(2025, DECEMBER, 31));

        verify(companyClosureService, times(2)).getCompanyClosureEntries();
        verifyNoMoreInteractions(companyClosureService);
    }

    @Test
    void showsCreateFormAgainOnErrors() throws Exception {
        givenChristmasEve();

        final CompanyClosurePeriod christmas = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 26));
        final MvcResult rejected = perform(withPeriod(withNames(post("/web/company-closure/new"), "Heiligabend", "", "", ""), "", christmas)
            .param("dayLength", "FULL")
            .param("validFrom", "06.11.2026"))
            .andExpect(redirectedUrl("/web/company-closure/new"))
            .andReturn();

        final MvcResult result = perform(get("/web/company-closure/new").flashAttrs(storedInSession(rejected.getFlashMap())))
            .andExpect(view().name("companyclosure/company_closure_form"))
            .andExpect(model().attributeHasFieldErrorCode("companyClosure", "period", "company-closure.error.period.overlap"))
            .andExpect(model().attributeDoesNotExist("companyClosureId"))
            .andExpect(model().attributeExists("minValidFrom", "namePlaceholders", "dayLengths"))
            .andReturn();

        // the form keeps the rejected input instead of the defaults of a new closure day
        final CompanyClosureFormDto form = (CompanyClosureFormDto) result.getModelAndView().getModel().get("companyClosure");
        assertThat(form.getPeriod().toPeriod()).isEqualTo(christmas);
        assertThat(form.getDayLength()).isEqualTo(FULL);
        assertThat(form.nameFor(GERMAN)).isEqualTo("Heiligabend");

        verify(companyClosureService, never()).createCompanyClosure(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void showsCreateFormAgainWhenDayAndMonthAreNotNumbers() throws Exception {

        final MvcResult rejected = perform(withNames(post("/web/company-closure/new"), "Brückentag", "", "", "")
            .param("period.startDay", "x")
            .param("period.startMonth", "Mai")
            .param("period.endDay", "15")
            .param("period.endMonth", "5")
            .param("dayLength", "FULL")
            .param("validFrom", "06.11.2026"))
            .andExpect(redirectedUrl("/web/company-closure/new"))
            .andReturn();

        perform(get("/web/company-closure/new").flashAttrs(storedInSession(rejected.getFlashMap())))
            .andExpect(view().name("companyclosure/company_closure_form"))
            .andExpect(model().attributeHasFieldErrorCode("companyClosure", "period.startDay", "typeMismatch"))
            .andExpect(model().attributeHasFieldErrorCode("companyClosure", "period.startMonth", "typeMismatch"))
            .andExpect(model().attributeErrorCount("companyClosure", 2));

        verify(companyClosureService, never()).createCompanyClosure(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void unknownIdIs404() throws Exception {
        givenChristmasEve();

        perform(get("/web/company-closure/99/edit")).andExpect(status().isNotFound());
        perform(withNames(post("/web/company-closure/99/edit"), "Brückentag", "", "", "")
            .param("dayLength", "FULL")
            .param("validFrom", "06.11.2026"))
            .andExpect(status().isNotFound());

        verify(companyClosureService, never()).updateCompanyClosure(any(), any(), any(), any(), any(), any());
    }

    /**
     * The session is stored in the database, so the flash attributes of a redirect are serialized.
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> storedInSession(FlashMap flashMap) throws IOException, ClassNotFoundException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(flashMap);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (Map<String, Object>) in.readObject();
        }
    }

    private void givenChristmasEve() {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2026, JANUARY, 1)));
        final CompanyClosureEntry christmasEve = new CompanyClosureEntry(1L, CompanyClosureViewControllerTest::christmasEveName, Map.of(), versions);
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve));
    }

    private static StaticMessageSource messageSource() {
        final StaticMessageSource messageSource = new StaticMessageSource();
        for (Locale locale : List.of(GERMAN, GERMAN_AUSTRIA)) {
            messageSource.addMessage("absences.overview.company-closure", locale, "Betriebsruhe");
            messageSource.addMessage("company-closure.data.names.placeholder", locale, "Leer: „{0}“");
        }
        messageSource.addMessage("absences.overview.company-closure", ENGLISH, "Company closure");
        messageSource.addMessage("company-closure.data.names.placeholder", ENGLISH, "Empty: “{0}”");
        messageSource.addMessage("absences.overview.company-closure", GREEK, "Αργία επιχείρησης");
        messageSource.addMessage("company-closure.data.names.placeholder", GREEK, "Κενό: «{0}»");
        return messageSource;
    }

    private static String christmasEveName(Locale locale) {
        return switch (locale.getLanguage()) {
            case "en" -> "Christmas Eve";
            case "el" -> "Παραμονή Χριστουγέννων";
            default -> "Heiligabend";
        };
    }

    /**
     * adds the names in the order of the form: german, german (austria), english and greek
     */
    private static MockHttpServletRequestBuilder withNames(MockHttpServletRequestBuilder builder, String german,
                                                           String germanAustria, String english, String greek) {
        final List<Locale> locales = List.of(GERMAN, GERMAN_AUSTRIA, ENGLISH, GREEK);
        final List<String> names = List.of(german, germanAustria, english, greek);
        for (int index = 0; index < locales.size(); index++) {
            builder.param("names[%d].locale".formatted(index), locales.get(index).toLanguageTag())
                .param("names[%d].name".formatted(index), names.get(index));
        }
        return builder;
    }

    /**
     * adds start and end of a period, prefix is the one of the field, e.g. '' or 'versions[0].'
     */
    private static MockHttpServletRequestBuilder withPeriod(MockHttpServletRequestBuilder builder, String prefix, CompanyClosurePeriod period) {
        return builder
            .param(prefix + "period.startDay", String.valueOf(period.start().getDayOfMonth()))
            .param(prefix + "period.startMonth", String.valueOf(period.start().getMonthValue()))
            .param(prefix + "period.endDay", String.valueOf(period.end().getDayOfMonth()))
            .param(prefix + "period.endMonth", String.valueOf(period.end().getMonthValue()));
    }

    private static Person person(Long id, String firstName) {
        final Person person = new Person(firstName.toLowerCase(), "Muster", firstName, firstName.toLowerCase() + "@example.org");
        person.setId(id);
        person.setPermissions(List.of(Role.USER));
        return person;
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return standaloneSetup(sut).build().perform(builder);
    }
}
