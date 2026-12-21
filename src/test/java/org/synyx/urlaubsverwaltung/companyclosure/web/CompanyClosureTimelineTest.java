package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.synyx.urlaubsverwaltung.application.vacationtype.ProvidedVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureExclusion;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Change;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.ChangeKind;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Changes;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Occurrence;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Today;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Version;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.PersonId;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Map;

import static java.time.Month.AUGUST;
import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeColor.YELLOW;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

class CompanyClosureTimelineTest {

    private static final LocalDate TODAY = LocalDate.of(2026, DECEMBER, 15);
    private static final Year THIS_YEAR = Year.of(2026);
    private static final Year NEXT_YEAR = Year.of(2027);
    private static final CompanyClosurePeriod CHRISTMAS_EVE = CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24));
    private static final CompanyClosurePeriod NEW_YEARS_EVE = CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31));
    private static final CompanyClosurePeriod SUMMER = new CompanyClosurePeriod(MonthDay.of(AUGUST, 3), MonthDay.of(AUGUST, 14));
    private static final CompanyClosurePeriod SHORTER_SUMMER = new CompanyClosurePeriod(MonthDay.of(AUGUST, 3), MonthDay.of(AUGUST, 7));

    @Test
    void ensureYearsAndTheirEntriesAreLatestFirstWithTodayBetweenPastAndComingDays() {
        final CompanyClosureEntry christmasEve = closure(1L, "Heiligabend", new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null));
        final CompanyClosureEntry summer = closure(2L, "Sommerpause", new CompanyClosureVersion(SUMMER, FULL, null));

        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(List.of(christmasEve, summer), THIS_YEAR, NEXT_YEAR, TODAY, Map.of(), Map.of(), GERMAN, false);

        assertThat(timeline).extracting(CompanyClosureTimelineYear::year).containsExactly(2027, 2026);
        assertThat(timeline.get(0).entries()).containsExactly(
            occurrence(1L, "Heiligabend", LocalDate.of(2027, DECEMBER, 24), LocalDate.of(2027, DECEMBER, 24), false),
            occurrence(2L, "Sommerpause", LocalDate.of(2027, AUGUST, 3), LocalDate.of(2027, AUGUST, 14), false));
        assertThat(timeline.get(1).entries()).containsExactly(
            occurrence(1L, "Heiligabend", LocalDate.of(2026, DECEMBER, 24), LocalDate.of(2026, DECEMBER, 24), false),
            new Today(TODAY),
            occurrence(2L, "Sommerpause", LocalDate.of(2026, AUGUST, 3), LocalDate.of(2026, AUGUST, 14), true));
    }

    @Test
    void ensureDaysOverTheNewYearAreOneOccurrenceInTheYearTheyStart() {
        final CompanyClosurePeriod christmasBreak = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(JANUARY, 2));
        final CompanyClosureEntry closure = closure(1L, "Weihnachtspause", new CompanyClosureVersion(christmasBreak, FULL, null));

        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(List.of(closure), THIS_YEAR, THIS_YEAR, TODAY, Map.of(), Map.of(), GERMAN, false);

        // the days starting in the year before reach into the first days of this year
        assertThat(timeline).extracting(CompanyClosureTimelineYear::year).containsExactly(2026, 2025);
        assertThat(timeline.get(0).entries()).filteredOn(Occurrence.class::isInstance).containsExactly(
            occurrence(1L, "Weihnachtspause", LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2027, JANUARY, 2), false));
        assertThat(timeline.get(1).entries()).containsExactly(
            occurrence(1L, "Weihnachtspause", LocalDate.of(2025, DECEMBER, 27), LocalDate.of(2026, JANUARY, 2), true));
    }

    @Test
    void ensureDaysOfAWholeYearAreOneOccurrencePerYear() {
        final CompanyClosurePeriod wholeYear = new CompanyClosurePeriod(MonthDay.of(JANUARY, 1), MonthDay.of(DECEMBER, 31));
        final CompanyClosureEntry closure = closure(1L, "Ganzjährig", new CompanyClosureVersion(wholeYear, FULL, null));

        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(List.of(closure), THIS_YEAR, THIS_YEAR, TODAY, Map.of(), GERMAN, false);

        assertThat(timeline).extracting(CompanyClosureTimelineYear::year).containsExactly(2026);
        assertThat(timeline.getFirst().entries()).containsExactly(
            new Today(TODAY),
            new Occurrence(LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31), 1L, "Ganzjährig", FULL, null, null, false, true));
    }

    @Test
    void ensureTodayIsAnOngoingOccurrence() {
        final CompanyClosurePeriod december = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 14), MonthDay.of(DECEMBER, 16));
        final CompanyClosureEntry closure = closure(1L, "Inventur", new CompanyClosureVersion(december, FULL, null));

        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(List.of(closure), THIS_YEAR, THIS_YEAR, TODAY, Map.of(), Map.of(), GERMAN, false);

        assertThat(timeline.getFirst().entries()).containsExactly(
            new Today(TODAY),
            new Occurrence(LocalDate.of(2026, DECEMBER, 14), LocalDate.of(2026, DECEMBER, 16), 1L, "Inventur", FULL, null, null, false, true));
    }

    @Test
    void ensureOccurrenceNamesAbsenceTypeAndColor() {
        final StaticMessageSource labels = new StaticMessageSource();
        labels.addMessage("application.data.vacationType.holiday", GERMAN, "Erholungsurlaub");
        final VacationType<?> holiday = ProvidedVacationType.builder(labels).id(42L).color(YELLOW).messageKey("application.data.vacationType.holiday").build();
        final CompanyClosureEntry summer = closure(1L, "Sommerpause", new CompanyClosureVersion(SUMMER, FULL, null, 42L));

        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(List.of(summer), NEXT_YEAR, NEXT_YEAR, TODAY, Map.of(42L, holiday), Map.of(), GERMAN, false);

        assertThat(timeline.getFirst().entries()).containsExactly(
            new Occurrence(LocalDate.of(2027, AUGUST, 3), LocalDate.of(2027, AUGUST, 14), 1L, "Sommerpause", FULL, "Erholungsurlaub", YELLOW, false, false));
    }

    @Test
    void ensureChangesOfOneDayAreOneEntryAndNameWhatChanged() {
        final LocalDate nextNewYear = LocalDate.of(2027, JANUARY, 1);
        final CompanyClosureEntry newYearsEve = closure(1L, "Silvester",
            new CompanyClosureVersion(NEW_YEARS_EVE, NOON, null),
            new CompanyClosureVersion(NEW_YEARS_EVE, FULL, nextNewYear));
        final CompanyClosureEntry summer = closure(2L, "Sommerpause",
            new CompanyClosureVersion(SUMMER, FULL, null),
            new CompanyClosureVersion(SHORTER_SUMMER, FULL, nextNewYear, 42L));

        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(List.of(newYearsEve, summer), NEXT_YEAR, NEXT_YEAR, TODAY, Map.of(), Map.of(), GERMAN, false);

        assertThat(timeline.getFirst().entries()).filteredOn(Changes.class::isInstance).containsExactly(
            new Changes(nextNewYear, false, List.of(
                new Change(1L, "Silvester", ChangeKind.CHANGED, NEW_YEARS_EVE, null, FULL, NOON, false, null, null),
                new Change(2L, "Sommerpause", ChangeKind.CHANGED, SHORTER_SUMMER, SUMMER, FULL, null, true, null, null))));
    }

    @Test
    void ensureChangesNameNewAndDroppedClosuresAndLeaveOutVersionsChangingNothing() {
        final LocalDate created = LocalDate.of(2026, JANUARY, 1);
        final CompanyClosureEntry closure = closure(1L, "Heiligabend",
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, created),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2026, AUGUST, 1)),
            new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, LocalDate.of(2027, JANUARY, 1)));

        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(List.of(closure), THIS_YEAR, NEXT_YEAR, TODAY, Map.of(), Map.of(), GERMAN, false);

        assertThat(timeline.get(0).entries()).containsExactly(
            new Changes(LocalDate.of(2027, JANUARY, 1), false, List.of(new Change(1L, "Heiligabend", ChangeKind.DROPPED, CHRISTMAS_EVE, null, ZERO, null, false, null, null))));
        assertThat(timeline.get(1).entries()).filteredOn(Changes.class::isInstance).containsExactly(
            new Changes(created, true, List.of(new Change(1L, "Heiligabend", ChangeKind.NEW, CHRISTMAS_EVE, null, FULL, null, false, null, null))));
    }

    @Test
    void ensureChangesNameExcludedPersonsAndPersonsIncludedAgain() {
        final LocalDate created = LocalDate.of(2026, JANUARY, 1);
        final LocalDate changed = LocalDate.of(2026, AUGUST, 1);
        final PersonId hans = new PersonId(1L);
        final PersonId anne = new PersonId(2L);
        final PersonId elena = new PersonId(3L);
        final CompanyClosureEntry closure = new CompanyClosureEntry(1L, locale -> "Inventur", Map.of(),
            List.of(new CompanyClosureVersion(SUMMER, FULL, created)), null, List.of(
            new CompanyClosureExclusion(hans, created, null),
            new CompanyClosureExclusion(anne, created, changed.minusDays(1)),
            new CompanyClosureExclusion(elena, changed, null)));
        final Map<PersonId, String> personNames = Map.of(hans, "Hans Dampf", anne, "Anne Roth", elena, "Elena Schneider");

        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(List.of(closure), THIS_YEAR, THIS_YEAR, TODAY, Map.of(), personNames, GERMAN, false);

        assertThat(timeline.getFirst().entries()).filteredOn(Changes.class::isInstance).containsExactly(
            new Changes(changed, true, List.of(
                Change.ofPersons(1L, "Inventur", ChangeKind.EXCLUDED, List.of("Elena Schneider")),
                Change.ofPersons(1L, "Inventur", ChangeKind.INCLUDED, List.of("Anne Roth")))),
            new Changes(created, true, List.of(
                new Change(1L, "Inventur", ChangeKind.NEW, SUMMER, null, FULL, null, false, null, null),
                Change.ofPersons(1L, "Inventur", ChangeKind.EXCLUDED, List.of("Anne Roth", "Hans Dampf")))));
    }

    @Test
    void ensureVersionsBecomeFieldsOfTheFormInsteadOfChanges() {
        final LocalDate nextNewYear = LocalDate.of(2027, JANUARY, 1);
        final CompanyClosureEntry newYearsEve = closure(1L, "Silvester",
            new CompanyClosureVersion(NEW_YEARS_EVE, NOON, null),
            new CompanyClosureVersion(NEW_YEARS_EVE, FULL, nextNewYear));

        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(List.of(newYearsEve), NEXT_YEAR, NEXT_YEAR, TODAY, Map.of(), Map.of(), GERMAN, true);

        assertThat(timeline.getFirst().entries()).containsExactly(
            occurrence(1L, "Silvester", LocalDate.of(2027, DECEMBER, 31), LocalDate.of(2027, DECEMBER, 31), false, FULL),
            new Version(nextNewYear));
    }

    private static CompanyClosureEntry closure(Long id, String name, CompanyClosureVersion... versions) {
        return new CompanyClosureEntry(id, locale -> name, Map.of(), List.of(versions));
    }

    private static Occurrence occurrence(Long id, String name, LocalDate start, LocalDate end, boolean past) {
        return occurrence(id, name, start, end, past, FULL);
    }

    private static Occurrence occurrence(Long id, String name, LocalDate start, LocalDate end, boolean past,
                                         DayLength dayLength) {
        return new Occurrence(start, end, id, name, dayLength, null, null, past, false);
    }
}
