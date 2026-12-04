package org.synyx.urlaubsverwaltung.companyclosure;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.MonthDay;

import static java.time.Month.DECEMBER;
import static java.time.Month.FEBRUARY;
import static java.time.Month.JANUARY;
import static java.time.Month.MARCH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;

class CompanyClosurePeriodTest {

    private static final CompanyClosurePeriod BETWEEN_THE_YEARS = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30));
    private static final CompanyClosurePeriod OVER_NEW_YEAR = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(JANUARY, 6));

    @Test
    void containsDaysOfPeriodWithinYear() {
        assertThat(BETWEEN_THE_YEARS.contains(MonthDay.of(DECEMBER, 27))).isTrue();
        assertThat(BETWEEN_THE_YEARS.contains(MonthDay.of(DECEMBER, 30))).isTrue();
        assertThat(BETWEEN_THE_YEARS.contains(MonthDay.of(DECEMBER, 26))).isFalse();
        assertThat(BETWEEN_THE_YEARS.contains(MonthDay.of(DECEMBER, 31))).isFalse();
    }

    @Test
    void containsDaysOfPeriodCrossingNewYear() {
        assertThat(OVER_NEW_YEAR.crossesNewYear()).isTrue();
        assertThat(OVER_NEW_YEAR.contains(MonthDay.of(DECEMBER, 24))).isTrue();
        assertThat(OVER_NEW_YEAR.contains(MonthDay.of(DECEMBER, 31))).isTrue();
        assertThat(OVER_NEW_YEAR.contains(MonthDay.of(JANUARY, 1))).isTrue();
        assertThat(OVER_NEW_YEAR.contains(MonthDay.of(JANUARY, 6))).isTrue();
        assertThat(OVER_NEW_YEAR.contains(MonthDay.of(DECEMBER, 23))).isFalse();
        assertThat(OVER_NEW_YEAR.contains(MonthDay.of(JANUARY, 7))).isFalse();
    }

    @Test
    void periodOverEndOfFebruaryContainsLeapDay() {
        final CompanyClosurePeriod period = new CompanyClosurePeriod(MonthDay.of(FEBRUARY, 27), MonthDay.of(MARCH, 2));
        assertThat(period.contains(LocalDate.of(2028, FEBRUARY, 29))).isTrue();
    }

    @Test
    void isSingleDay() {
        assertThat(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24)).isSingleDay()).isTrue();
        assertThat(BETWEEN_THE_YEARS.isSingleDay()).isFalse();
    }

    @Test
    void periodOfSeveralDaysAllowsWholeDaysOnly() {
        assertThat(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24)).allows(MORNING)).isTrue();
        assertThat(BETWEEN_THE_YEARS.allows(FULL)).isTrue();
        assertThat(BETWEEN_THE_YEARS.allows(MORNING)).isFalse();
    }
}
