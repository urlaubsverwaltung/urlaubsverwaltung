package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.junit.jupiter.api.Test;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;

class CompanyClosureFormDtoTest {

    private static final CompanyClosurePeriod CHRISTMAS_EVE = CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24));
    private static final LocalDate TODAY = LocalDate.of(2026, DECEMBER, 6);

    @Test
    void hasNewVersionWhenOnlyTheTypeDiffers() {
        final CompanyClosureFormDto form = new CompanyClosureFormDto();
        form.setPeriod(new CompanyClosurePeriodFormDto(CHRISTMAS_EVE));
        form.setDayLength(FULL);
        form.setVacationTypeId(43L);

        assertThat(form.hasNewVersion(christmasEveOfType(42L), TODAY)).isTrue();
        assertThat(form.hasNewVersion(christmasEveOfType(43L), TODAY)).isFalse();
    }

    @Test
    void hasNewVersionWhenTheTypeIsRemoved() {
        final CompanyClosureFormDto form = new CompanyClosureFormDto();
        form.setPeriod(new CompanyClosurePeriodFormDto(CHRISTMAS_EVE));
        form.setDayLength(FULL);

        assertThat(form.hasNewVersion(christmasEveOfType(42L), TODAY)).isTrue();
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

    private static CompanyClosureEntry christmasEveOfType(Long vacationTypeId) {
        return new CompanyClosureEntry(1L, locale -> "", Map.of(), List.of(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null, vacationTypeId)));
    }
}
