package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.junit.jupiter.api.Test;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;

import java.time.LocalDate;
import java.time.MonthDay;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;

class CompanyClosureFormDtoTest {

    private static final CompanyClosurePeriod CHRISTMAS_EVE = CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24));

    @Test
    void hasNewVersionWhenOnlyTheTypeDiffers() {
        final CompanyClosureFormDto form = new CompanyClosureFormDto();
        form.setPeriod(new CompanyClosurePeriodFormDto(CHRISTMAS_EVE));
        form.setDayLength(FULL);
        form.setVacationTypeId(43L);

        assertThat(form.hasNewVersion(CHRISTMAS_EVE, FULL, 42L)).isTrue();
        assertThat(form.hasNewVersion(CHRISTMAS_EVE, FULL, 43L)).isFalse();
    }

    @Test
    void hasNewVersionWhenTheTypeIsRemoved() {
        final CompanyClosureFormDto form = new CompanyClosureFormDto();
        form.setPeriod(new CompanyClosurePeriodFormDto(CHRISTMAS_EVE));
        form.setDayLength(FULL);

        assertThat(form.hasNewVersion(CHRISTMAS_EVE, FULL, 42L)).isTrue();
    }

    @Test
    void newVersionCarriesTheType() {
        final CompanyClosureFormDto form = new CompanyClosureFormDto();
        form.setPeriod(new CompanyClosurePeriodFormDto(CHRISTMAS_EVE));
        form.setDayLength(FULL);
        form.setVacationTypeId(42L);
        form.setValidFrom(LocalDate.of(2027, JANUARY, 1));

        assertThat(form.toNewVersion()).isEqualTo(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1), 42L));
    }

    @Test
    void versionIsChangedWhenOnlyTheTypeDiffers() {
        final CompanyClosureVersion original = new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1), 42L);
        final CompanyClosureVersionFormDto version = new CompanyClosureVersionFormDto(original);

        assertThat(version.getVacationTypeId()).isEqualTo(42L);
        assertThat(version.isChanged(original)).isFalse();

        version.setVacationTypeId(null);
        assertThat(version.isChanged(original)).isTrue();
        assertThat(version.toVersion()).isEqualTo(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1), null));
    }
}
