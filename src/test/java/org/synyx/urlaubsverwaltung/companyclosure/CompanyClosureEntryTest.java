package org.synyx.urlaubsverwaltung.companyclosure;

import org.junit.jupiter.api.Test;
import org.synyx.urlaubsverwaltung.person.PersonId;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.JULY;
import static java.time.Month.JUNE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

class CompanyClosureEntryTest {

    private static final CompanyClosurePeriod BETWEEN_THE_YEARS = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30));
    private static final CompanyClosurePeriod OVER_NEW_YEAR = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(JANUARY, 2));

    @Test
    void isExcludedOnTheDaysOfAnExclusionOfThePerson() {
        final PersonId marlene = new PersonId(1L);
        final CompanyClosureExclusion exclusion = new CompanyClosureExclusion(marlene, LocalDate.of(2026, DECEMBER, 28), null);
        final CompanyClosureEntry sut = new CompanyClosureEntry(1L, locale -> "", Map.of(), List.of(new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, null)), null, List.of(exclusion));

        assertThat(sut.isExcluded(marlene, LocalDate.of(2026, DECEMBER, 27))).isFalse();
        assertThat(sut.isExcluded(marlene, LocalDate.of(2026, DECEMBER, 28))).isTrue();
        assertThat(sut.isExcluded(new PersonId(2L), LocalDate.of(2026, DECEMBER, 28))).isFalse();
    }

    @Test
    void excludedPersonIdsAreThoseOfExclusionsWithoutEnd() {
        final CompanyClosureEntry sut = new CompanyClosureEntry(1L, locale -> "", Map.of(), List.of(new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, null)), null, List.of(
            new CompanyClosureExclusion(new PersonId(1L), LocalDate.of(2026, JANUARY, 1), null),
            new CompanyClosureExclusion(new PersonId(2L), LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, JULY, 31))));

        assertThat(sut.excludedPersonIds()).containsExactly(new PersonId(1L));
    }

    @Test
    void withExcludedPersonsChangesTheExclusionsFromTheDate() {
        final CompanyClosureEntry entry = new CompanyClosureEntry(1L, locale -> "", Map.of(), List.of(new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, null)), null, List.of(
            new CompanyClosureExclusion(new PersonId(1L), LocalDate.of(2026, JANUARY, 1), null)));

        final CompanyClosureEntry sut = entry.withExcludedPersons(Set.of(new PersonId(2L)), LocalDate.of(2026, JULY, 1));

        assertThat(sut.exclusions()).containsExactly(
            new CompanyClosureExclusion(new PersonId(1L), LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, JUNE, 30)),
            new CompanyClosureExclusion(new PersonId(2L), LocalDate.of(2026, JULY, 1), null));
        assertThat(sut.versions()).isEqualTo(entry.versions());
    }

    @Test
    void closedDayLengthOnTypedDayIsZero() {
        final CompanyClosureEntry sut = entry(new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, null, 42L));

        final LocalDate date = LocalDate.of(2026, DECEMBER, 28);
        assertThat(sut.closedDayLengthOn(date)).isEqualTo(ZERO);
        assertThat(sut.dayLengthOn(date)).isEqualTo(FULL);
        assertThat(sut.vacationTypeIdOn(date)).isEqualTo(Optional.of(42L));
    }

    @Test
    void untypedDayIsClosedAndHasNoType() {
        final CompanyClosureEntry sut = entry(new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, null));

        assertThat(sut.closedDayLengthOn(LocalDate.of(2026, DECEMBER, 28))).isEqualTo(FULL);
        assertThat(sut.vacationTypeIdOn(LocalDate.of(2026, DECEMBER, 28))).isEmpty();
        assertThat(sut.vacationTypeIdOn(LocalDate.of(2026, DECEMBER, 31))).isEmpty();
    }

    @Test
    void typeDecidedPerDayByVersion() {
        final CompanyClosureEntry sut = entry(
            new CompanyClosureVersion(OVER_NEW_YEAR, FULL, null),
            new CompanyClosureVersion(OVER_NEW_YEAR, FULL, LocalDate.of(2027, JANUARY, 1), 42L));

        assertThat(sut.closedDayLengthOn(LocalDate.of(2026, DECEMBER, 31))).isEqualTo(FULL);
        assertThat(sut.closedDayLengthOn(LocalDate.of(2027, JANUARY, 1))).isEqualTo(ZERO);
    }

    @Test
    void validFromsLeaveOutTheInitialVersion() {
        final CompanyClosureEntry sut = entry(
            new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, null),
            new CompanyClosureVersion(BETWEEN_THE_YEARS, ZERO, LocalDate.of(2026, JANUARY, 1)),
            new CompanyClosureVersion(OVER_NEW_YEAR, FULL, LocalDate.of(2027, JANUARY, 1)));

        final List<LocalDate> actual = sut.validFroms();
        assertThat(actual).containsExactly(LocalDate.of(2026, JANUARY, 1), LocalDate.of(2027, JANUARY, 1));
    }

    @Test
    void occurrenceYearOfNewYearDaysIsYearBefore() {
        final CompanyClosureEntry sut = entry(new CompanyClosureVersion(OVER_NEW_YEAR, FULL, null));

        assertThat(sut.occurrenceYear(LocalDate.of(2027, JANUARY, 2))).isEqualTo(2026);
        assertThat(sut.occurrenceYear(LocalDate.of(2026, DECEMBER, 27))).isEqualTo(2026);
    }

    @Test
    void occurrenceYearOfPeriodWithinTheYearIsTheYearOfTheDate() {
        final CompanyClosureEntry sut = entry(new CompanyClosureVersion(new CompanyClosurePeriod(MonthDay.of(JULY, 1), MonthDay.of(JULY, 14)), FULL, null));

        assertThat(sut.occurrenceYear(LocalDate.of(2026, JULY, 1))).isEqualTo(2026);
    }

    private static CompanyClosureEntry entry(CompanyClosureVersion... versions) {
        return new CompanyClosureEntry(1L, locale -> "name", Map.of(), List.of(versions));
    }
}
