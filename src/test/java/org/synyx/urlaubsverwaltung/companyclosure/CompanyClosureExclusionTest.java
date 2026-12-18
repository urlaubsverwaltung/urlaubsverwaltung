package org.synyx.urlaubsverwaltung.companyclosure;

import org.junit.jupiter.api.Test;
import org.synyx.urlaubsverwaltung.person.PersonId;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.JULY;
import static java.time.Month.NOVEMBER;
import static org.assertj.core.api.Assertions.assertThat;

class CompanyClosureExclusionTest {

    private static final PersonId MARLENE = new PersonId(1L);
    private static final PersonId PETER = new PersonId(2L);
    private static final LocalDate JANUARY_FIRST = LocalDate.of(2026, JANUARY, 1);
    private static final LocalDate JULY_31 = LocalDate.of(2026, JULY, 31);
    private static final LocalDate TODAY = LocalDate.of(2026, NOVEMBER, 6);

    @Test
    void includesTheDaysFromItsStartToItsEnd() {
        final CompanyClosureExclusion sut = new CompanyClosureExclusion(MARLENE, JANUARY_FIRST, TODAY);

        assertThat(sut.includes(JANUARY_FIRST.minusDays(1))).isFalse();
        assertThat(sut.includes(JANUARY_FIRST)).isTrue();
        assertThat(sut.includes(TODAY)).isTrue();
        assertThat(sut.includes(TODAY.plusDays(1))).isFalse();
    }

    @Test
    void includesEveryDayFromItsStartWithoutEnd() {
        final CompanyClosureExclusion sut = new CompanyClosureExclusion(MARLENE, JANUARY_FIRST, null);

        assertThat(sut.includes(JANUARY_FIRST.minusDays(1))).isFalse();
        assertThat(sut.includes(LocalDate.of(2099, DECEMBER, 31))).isTrue();
        assertThat(sut.isCurrent()).isTrue();
    }

    @Test
    void selectedPersonIsExcludedFromTheGivenDate() {
        final List<CompanyClosureExclusion> actual = CompanyClosureExclusion.withSelection(List.of(), Set.of(MARLENE), TODAY);

        assertThat(actual).containsExactly(new CompanyClosureExclusion(MARLENE, TODAY, null));
    }

    @Test
    void personNoLongerSelectedIsExcludedUntilTheDayBefore() {
        final List<CompanyClosureExclusion> exclusions = List.of(new CompanyClosureExclusion(MARLENE, JANUARY_FIRST, null));

        final List<CompanyClosureExclusion> actual = CompanyClosureExclusion.withSelection(exclusions, Set.of(), TODAY);

        assertThat(actual).containsExactly(new CompanyClosureExclusion(MARLENE, JANUARY_FIRST, TODAY.minusDays(1)));
    }

    @Test
    void exclusionStartingAtTheGivenDateOrLaterIsDroppedWhenNoLongerSelected() {
        final List<CompanyClosureExclusion> exclusions = List.of(
            new CompanyClosureExclusion(MARLENE, TODAY, null),
            new CompanyClosureExclusion(PETER, TODAY.plusDays(10), null));

        final List<CompanyClosureExclusion> actual = CompanyClosureExclusion.withSelection(exclusions, Set.of(), TODAY);

        assertThat(actual).isEmpty();
    }

    @Test
    void personSelectedAgainGetsANewExclusionAndKeepsThePastOne() {
        final CompanyClosureExclusion past = new CompanyClosureExclusion(MARLENE, JANUARY_FIRST, JULY_31);
        final List<CompanyClosureExclusion> exclusions = List.of(past);

        final List<CompanyClosureExclusion> actual = CompanyClosureExclusion.withSelection(exclusions, Set.of(MARLENE), TODAY);

        assertThat(actual).containsExactly(past, new CompanyClosureExclusion(MARLENE, TODAY, null));
    }

    @Test
    void unchangedSelectionKeepsTheExclusions() {
        final List<CompanyClosureExclusion> exclusions = List.of(
            new CompanyClosureExclusion(MARLENE, JANUARY_FIRST, null),
            new CompanyClosureExclusion(PETER, JANUARY_FIRST, TODAY.minusDays(20)));

        final List<CompanyClosureExclusion> actual = CompanyClosureExclusion.withSelection(exclusions, Set.of(MARLENE), TODAY);

        assertThat(actual).isEqualTo(exclusions);
    }
}
