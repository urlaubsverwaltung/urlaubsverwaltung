package org.synyx.urlaubsverwaltung.companyvacation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureChangedEvent;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;

import static java.time.Month.AUGUST;
import static java.time.Month.DECEMBER;
import static java.time.Month.FEBRUARY;
import static java.time.Month.JANUARY;
import static java.time.Month.JULY;
import static java.time.Month.JUNE;
import static java.time.Month.MARCH;
import static java.time.Month.MAY;
import static java.time.ZoneOffset.UTC;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.atLeastOnce;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

@ExtendWith(MockitoExtension.class)
class CompanyVacationServiceImplTest {

    private static final LocalDate CHRISTMAS_EVE = LocalDate.of(2026, DECEMBER, 24);

    private CompanyVacationServiceImpl sut;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private CompanyClosureService companyClosureService;

    @BeforeEach
    void setUp() {
        sut = new CompanyVacationServiceImpl(companyClosureService, Clock.fixed(Instant.parse("2026-11-06T10:00:00Z"), UTC), applicationEventPublisher);
    }

    @Test
    void publishesChristmasEveWithSourceIdOfSettings() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve(NOON)));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(1L));

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published).containsOnlyKeys("settings-christmas-eve-2026", "settings-christmas-eve-2027");
        assertThat(published.get("settings-christmas-eve-2026")).satisfies(event -> {
            assertThat(event.dayLength()).isEqualTo(NOON);
            assertThat(event.startDate()).isEqualTo(CHRISTMAS_EVE);
            assertThat(event.endDate()).isEqualTo(CHRISTMAS_EVE);
        });
        assertThat(published.get("settings-christmas-eve-2027")).satisfies(event -> {
            assertThat(event.dayLength()).isEqualTo(NOON);
            assertThat(event.startDate()).isEqualTo(CHRISTMAS_EVE.plusYears(1));
            assertThat(event.endDate()).isEqualTo(CHRISTMAS_EVE.plusYears(1));
        });
        assertThat(deletedSourceIds()).contains("settings-christmas-eve-new-year-2026", "settings-christmas-eve-new-year-2027");
    }

    @Test
    void deletesEventsWithoutYearPublishedBeforeTheNextYearWasPublished() {
        final CompanyClosurePeriod betweenTheYears = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry(3L, version(betweenTheYears, FULL, LocalDate.of(2026, JANUARY, 1)))));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        assertThat(deletedSourceIds()).contains("company-closure-3", "company-closure-3-new-year");
    }

    @Test
    void deletesNewYearsEveWithoutClosure() {
        final CompanyClosureEntry newYearsEve = entry(2L, version(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31)), ZERO, null));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(newYearsEve));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(2L));

        assertThat(publishedEvents()).isEmpty();
        assertThat(deletedSourceIds()).contains("settings-new-years-eve-2026", "settings-new-years-eve-2027");
    }

    @Test
    void publishesOneEventPerYearForPeriodOfSeveralDays() {
        final CompanyClosurePeriod betweenTheYears = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30));
        final CompanyClosureEntry entry = entry(3L, version(betweenTheYears, FULL, LocalDate.of(2026, JANUARY, 1)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published).containsOnlyKeys("company-closure-3-2026", "company-closure-3-2027");
        assertThat(published.get("company-closure-3-2026")).satisfies(event -> {
            assertThat(event.dayLength()).isEqualTo(FULL);
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2026, DECEMBER, 27));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2026, DECEMBER, 30));
        });
        assertThat(published.get("company-closure-3-2027")).satisfies(event -> {
            assertThat(event.dayLength()).isEqualTo(FULL);
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 27));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 30));
        });
    }

    @Test
    void publishesClosureOfTheNextYearBeforeItStarts() {
        sut = new CompanyVacationServiceImpl(companyClosureService, Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), UTC), applicationEventPublisher);
        final CompanyClosurePeriod february = new CompanyClosurePeriod(MonthDay.of(FEBRUARY, 2), MonthDay.of(FEBRUARY, 6));
        final CompanyClosureEntry entry = entry(3L, version(february, FULL, LocalDate.of(2027, JANUARY, 1)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published).containsOnlyKeys("company-closure-3-2027");
        assertThat(published.get("company-closure-3-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, FEBRUARY, 2));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, FEBRUARY, 6));
        });
        assertThat(deletedSourceIds()).contains("company-closure-3-2026");
    }

    @Test
    void periodOverNewYearEndsOnDecember31AndContinuesWithTheDaysFromNewYear() {
        final CompanyClosurePeriod overNewYear = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(JANUARY, 6));
        final CompanyClosureEntry entry = entry(3L, version(overNewYear, FULL, LocalDate.of(2026, JANUARY, 1)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published).containsOnlyKeys("company-closure-3-new-year-2026", "company-closure-3-2026",
            "company-closure-3-new-year-2027", "company-closure-3-2027");
        assertThat(published.get("company-closure-3-new-year-2026")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2026, JANUARY, 1));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2026, JANUARY, 6));
        });
        assertThat(published.get("company-closure-3-2026")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2026, DECEMBER, 27));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2026, DECEMBER, 31));
        });
        assertThat(published.get("company-closure-3-new-year-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, JANUARY, 1));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, JANUARY, 6));
        });
        assertThat(published.get("company-closure-3-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 27));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 31));
        });
    }

    @Test
    void publishesTheNewYearAndTheYearAfterOnTurnOfTheYear() {
        final Clock newYear = Clock.fixed(Instant.parse("2027-01-01T03:00:00Z"), UTC);
        sut = new CompanyVacationServiceImpl(companyClosureService, newYear, applicationEventPublisher);
        final CompanyClosurePeriod overNewYear = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(JANUARY, 6));
        final CompanyClosureEntry entry = entry(3L, version(overNewYear, FULL, LocalDate.of(2026, JANUARY, 1)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.publishCompanyEvents();

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published).containsOnlyKeys("company-closure-3-new-year-2027", "company-closure-3-2027",
            "company-closure-3-new-year-2028", "company-closure-3-2028");
        assertThat(published.get("company-closure-3-new-year-2027")).satisfies(event -> {
            assertThat(event.dayLength()).isEqualTo(FULL);
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, JANUARY, 1));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, JANUARY, 6));
        });
        assertThat(published.get("company-closure-3-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 24));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 31));
        });
        assertThat(published.get("company-closure-3-new-year-2028")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2028, JANUARY, 1));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2028, JANUARY, 6));
        });
    }

    @Test
    void daysFromNewYearEndWhereAVersionStartingInJanuaryShortensThePeriod() {
        sut = new CompanyVacationServiceImpl(companyClosureService, Clock.fixed(Instant.parse("2027-01-02T10:00:00Z"), UTC), applicationEventPublisher);
        final CompanyClosurePeriod overNewYear = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(JANUARY, 6));
        final CompanyClosurePeriod shortened = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(JANUARY, 2));
        final CompanyClosureEntry entry = entry(3L, MonthDay.of(DECEMBER, 24), List.of(
            version(overNewYear, FULL, LocalDate.of(2026, JANUARY, 1)),
            version(shortened, FULL, LocalDate.of(2027, JANUARY, 4))));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published.get("company-closure-3-new-year-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, JANUARY, 1));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, JANUARY, 3));
        });
        assertThat(published.get("company-closure-3-new-year-2028")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2028, JANUARY, 1));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2028, JANUARY, 2));
        });
    }

    @Test
    void daysFromNewYearContinueWhereAVersionStartingInJanuaryExtendsThePeriod() {
        sut = new CompanyVacationServiceImpl(companyClosureService, Clock.fixed(Instant.parse("2027-01-02T10:00:00Z"), UTC), applicationEventPublisher);
        final CompanyClosurePeriod overNewYear = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(JANUARY, 6));
        final CompanyClosurePeriod extended = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(JANUARY, 10));
        final CompanyClosureEntry entry = entry(3L, MonthDay.of(DECEMBER, 24), List.of(
            version(overNewYear, FULL, LocalDate.of(2026, JANUARY, 1)),
            version(extended, FULL, LocalDate.of(2027, JANUARY, 4))));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published.get("company-closure-3-new-year-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, JANUARY, 1));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, JANUARY, 10));
        });
        assertThat(published.get("company-closure-3-new-year-2028")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2028, JANUARY, 1));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2028, JANUARY, 10));
        });
    }

    @Test
    void closureCreatedAfterItsFirstDayStartsAtValidFrom() {
        final Clock afterFirstDay = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), UTC);
        sut = new CompanyVacationServiceImpl(companyClosureService, afterFirstDay, applicationEventPublisher);
        final CompanyClosurePeriod betweenTheYears = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30));
        final CompanyClosureEntry entry = entry(3L, version(betweenTheYears, FULL, LocalDate.of(2026, DECEMBER, 28)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published.get("company-closure-3-2026")).satisfies(event -> {
            assertThat(event.dayLength()).isEqualTo(FULL);
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2026, DECEMBER, 28));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2026, DECEMBER, 30));
        });
        assertThat(published.get("company-closure-3-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 27));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 30));
        });
    }

    @Test
    void periodOverNewYearCreatedInJanuaryStartsAtValidFrom() {
        final Clock januarySecond = Clock.fixed(Instant.parse("2027-01-02T10:00:00Z"), UTC);
        sut = new CompanyVacationServiceImpl(companyClosureService, januarySecond, applicationEventPublisher);
        final CompanyClosurePeriod overNewYear = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(JANUARY, 6));
        final CompanyClosureEntry entry = entry(3L, version(overNewYear, FULL, LocalDate.of(2027, JANUARY, 2)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        assertThat(publishedEvents().get("company-closure-3-new-year-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, JANUARY, 2));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, JANUARY, 6));
        });
    }

    @Test
    void deletesEventOfDayPublishedBeforeClosuresCoveredAPeriod() {
        final CompanyClosureEntry entry = entry(3L, version(CompanyClosurePeriod.of(MonthDay.of(MAY, 15)), FULL, LocalDate.of(2026, JANUARY, 1)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        assertThat(deletedSourceIds()).contains("company-closure-05-15");
        assertThat(publishedEvents()).containsOnlyKeys("company-closure-3-2026", "company-closure-3-2027");
    }

    @Test
    void deletesEventOfDayPublishedBeforeClosuresCoveredAPeriodAfterItsPeriodMoved() {
        final CompanyClosurePeriod moved = new CompanyClosurePeriod(MonthDay.of(MAY, 20), MonthDay.of(MAY, 22));
        final CompanyClosureEntry entry = entry(3L, MonthDay.of(MAY, 15), List.of(version(moved, FULL, LocalDate.of(2026, JANUARY, 1))));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        assertThat(deletedSourceIds()).contains("company-closure-05-15");
    }

    @Test
    void publishesPeriodOfVersionStartingLaterInTheYear() {
        sut = new CompanyVacationServiceImpl(companyClosureService, Clock.fixed(Instant.parse("2026-02-01T10:00:00Z"), UTC), applicationEventPublisher);
        final CompanyClosurePeriod summer = new CompanyClosurePeriod(MonthDay.of(AUGUST, 3), MonthDay.of(AUGUST, 14));
        final CompanyClosurePeriod movedSummer = new CompanyClosurePeriod(MonthDay.of(AUGUST, 10), MonthDay.of(AUGUST, 21));
        final CompanyClosureEntry entry = entry(3L, MonthDay.of(AUGUST, 3), List.of(
            version(summer, FULL, LocalDate.of(2026, JANUARY, 1)),
            version(movedSummer, FULL, LocalDate.of(2026, JUNE, 1))));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published.get("company-closure-3-2026")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2026, AUGUST, 10));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2026, AUGUST, 21));
        });
        assertThat(published.get("company-closure-3-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, AUGUST, 10));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, AUGUST, 21));
        });
    }

    @Test
    void publishesNextRunOfClosedDaysOfTheYear() {
        sut = new CompanyVacationServiceImpl(companyClosureService, Clock.fixed(Instant.parse("2026-06-01T10:00:00Z"), UTC), applicationEventPublisher);
        final CompanyClosurePeriod march = new CompanyClosurePeriod(MonthDay.of(MARCH, 2), MonthDay.of(MARCH, 6));
        final CompanyClosurePeriod december = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 21), MonthDay.of(DECEMBER, 23));
        final CompanyClosureEntry entry = entry(3L, MonthDay.of(MARCH, 2), List.of(
            version(march, FULL, LocalDate.of(2026, JANUARY, 1)),
            version(december, FULL, LocalDate.of(2026, JULY, 1))));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        final Map<String, CompanyVacationPublishedEvent> published = publishedEvents();
        assertThat(published.get("company-closure-3-2026")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2026, DECEMBER, 21));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2026, DECEMBER, 23));
        });
        assertThat(published.get("company-closure-3-2027")).satisfies(event -> {
            assertThat(event.startDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 21));
            assertThat(event.endDate()).isEqualTo(LocalDate.of(2027, DECEMBER, 23));
        });
    }

    @Test
    void closureStartingOnChristmasEveCreatedByAUserGetsItsOwnSourceId() {
        final CompanyClosurePeriod christmas = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 26));
        final CompanyClosureEntry entry = entry(3L, version(christmas, FULL, LocalDate.of(2026, JANUARY, 1)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(3L));

        assertThat(publishedEvents()).containsOnlyKeys("company-closure-3-2026", "company-closure-3-2027");
    }

    @Test
    void publishCompanyEventsCoversAllEntries() {
        final CompanyClosureEntry newYearsEve = entry(2L, version(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31)), ZERO, null));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve(NOON), newYearsEve));

        sut.publishCompanyEvents();

        assertThat(publishedEvents()).containsOnlyKeys("settings-christmas-eve-2026", "settings-christmas-eve-2027");
        assertThat(deletedSourceIds()).contains("settings-new-years-eve-2026", "settings-new-years-eve-2027");
    }

    @Test
    void typedEntryPublishesDeletedEvent() {
        final CompanyClosureEntry typed = entry(1L, new CompanyClosureVersion(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24)), FULL, null, 42L));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(typed));

        sut.handleCompanyClosureChangedEvent(new CompanyClosureChangedEvent(1L));

        assertThat(publishedEvents()).isEmpty();
        assertThat(deletedSourceIds()).contains("settings-christmas-eve-2026", "settings-christmas-eve-2027");
    }

    private Map<String, CompanyVacationPublishedEvent> publishedEvents() {
        final ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher, atLeastOnce()).publishEvent(captor.capture());
        return captor.getAllValues().stream()
            .filter(CompanyVacationPublishedEvent.class::isInstance)
            .map(CompanyVacationPublishedEvent.class::cast)
            .collect(toMap(CompanyVacationPublishedEvent::sourceId, identity()));
    }

    private List<String> deletedSourceIds() {
        final ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher, atLeastOnce()).publishEvent(captor.capture());
        return captor.getAllValues().stream()
            .filter(CompanyVacationDeletedEvent.class::isInstance)
            .map(CompanyVacationDeletedEvent.class::cast)
            .map(CompanyVacationDeletedEvent::sourceId)
            .toList();
    }

    private static CompanyClosureEntry christmasEve(DayLength dayLength) {
        return entry(1L, version(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24)), dayLength, null));
    }

    private static CompanyClosureEntry entry(Long id, CompanyClosureVersion version) {
        return entry(id, version.period().start(), List.of(version));
    }

    private static CompanyClosureEntry entry(Long id, MonthDay legacyDay, List<CompanyClosureVersion> versions) {
        return new CompanyClosureEntry(id, locale -> "name", Map.of(), versions, legacyDay);
    }

    private static CompanyClosureVersion version(CompanyClosurePeriod period, DayLength dayLength, LocalDate validFrom) {
        return new CompanyClosureVersion(period, dayLength, validFrom);
    }
}
