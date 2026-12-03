package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.junit.jupiter.api.Test;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyVacationPlanner.LinkedApplication;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyVacationPlanner.Plan;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyVacationPlanner.PlannedRun;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

class CompanyVacationPlannerTest {

    private static final LocalDate FROM = LocalDate.of(2026, DECEMBER, 27);
    private static final LocalDate TO = LocalDate.of(2027, JANUARY, 2);
    private static final LocalDate DEC_28 = LocalDate.of(2026, DECEMBER, 28);
    private static final LocalDate DEC_29 = LocalDate.of(2026, DECEMBER, 29);
    private static final LocalDate DEC_30 = LocalDate.of(2026, DECEMBER, 30);
    private static final LocalDate DEC_31 = LocalDate.of(2026, DECEMBER, 31);
    private static final LocalDate JAN_1 = LocalDate.of(2027, JANUARY, 1);

    private static final Function<LocalDate, DayLength> FULL_WORKING_TIME = CompanyVacationPlannerTest::mondayToFriday;
    private static final Function<LocalDate, DayLength> NOTHING_COVERED = date -> ZERO;

    @Test
    void fullWeekGivesOneRunOverWeekend() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, NOTHING_COVERED, Set.of());

        assertThat(runs).containsExactly(new PlannedRun(DEC_28, JAN_1, FULL, 42L));
    }

    @Test
    void publicHolidayInsideDoesNotBreakRun() {
        final Function<LocalDate, DayLength> newYearHoliday = date -> date.equals(JAN_1) ? ZERO : mondayToFriday(date);

        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, newYearHoliday, NOTHING_COVERED, Set.of());

        assertThat(runs).containsExactly(new PlannedRun(DEC_28, DEC_31, FULL, 42L));
    }

    @Test
    void ownFullDayInsideSplitsRun() {
        final Function<LocalDate, DayLength> coveredDec30 = date -> date.equals(DEC_30) ? FULL : ZERO;

        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, coveredDec30, Set.of());

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_28, DEC_29, FULL, 42L),
            new PlannedRun(DEC_31, JAN_1, FULL, 42L)
        );
    }

    @Test
    void ownMorningLeavesNoonOfFullClosureDay() {
        final Function<LocalDate, DayLength> morningDec30 = date -> date.equals(DEC_30) ? MORNING : ZERO;

        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, morningDec30, Set.of());

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_28, DEC_29, FULL, 42L),
            new PlannedRun(DEC_30, DEC_30, NOON, 42L),
            new PlannedRun(DEC_31, JAN_1, FULL, 42L)
        );
    }

    @Test
    void halfDayWorkingTimeOfFullClosureDayGivesSingleHalfDayRun() {
        final Function<LocalDate, DayLength> christmasEveLike = date -> date.equals(DEC_30) ? MORNING : mondayToFriday(date);

        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, christmasEveLike, NOTHING_COVERED, Set.of());

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_28, DEC_29, FULL, 42L),
            new PlannedRun(DEC_30, DEC_30, MORNING, 42L),
            new PlannedRun(DEC_31, JAN_1, FULL, 42L)
        );
    }

    @Test
    void newYearDaysBelongToOccurrenceOfYearBefore() {
        final List<PlannedRun> exceptedIn2026 = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, NOTHING_COVERED, Set.of(2026));
        assertThat(exceptedIn2026).isEmpty();

        final List<PlannedRun> exceptedIn2027 = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, NOTHING_COVERED, Set.of(2027));
        assertThat(exceptedIn2027).containsExactly(new PlannedRun(DEC_28, JAN_1, FULL, 42L));
    }

    @Test
    void untypedVersionWantsNothing() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(null), FROM, TO, FULL_WORKING_TIME, NOTHING_COVERED, Set.of());

        assertThat(runs).isEmpty();
    }

    @Test
    void planKeepsMatchingApplication() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_28, JAN_1, FULL, 42L));
        final List<LinkedApplication> existing = List.of(new LinkedApplication(1L, DEC_28, JAN_1, FULL, 42L));

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, LocalDate.of(2026, DECEMBER, 3));

        assertThat(plan.toCancel()).isEmpty();
        assertThat(plan.toCreate()).isEmpty();
    }

    @Test
    void planCancelsFutureMismatch() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_28, DEC_30, FULL, 42L));
        final List<LinkedApplication> existing = List.of(new LinkedApplication(1L, DEC_28, JAN_1, FULL, 42L));

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, LocalDate.of(2026, DECEMBER, 3));

        assertThat(plan.toCancel()).containsExactly(1L);
        assertThat(plan.toCreate()).containsExactly(new PlannedRun(DEC_28, DEC_30, FULL, 42L));
    }

    @Test
    void cancelFromInsideRunningApplicationKeepsDaysBefore() {
        final List<PlannedRun> wanted = List.of(
            new PlannedRun(DEC_28, DEC_29, FULL, 42L),
            new PlannedRun(DEC_31, JAN_1, FULL, 42L)
        );
        final List<LinkedApplication> existing = List.of(new LinkedApplication(1L, DEC_28, JAN_1, FULL, 42L));

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_30);

        assertThat(plan.toCancel()).containsExactly(1L);
        assertThat(plan.toCreate()).containsExactlyInAnyOrder(
            new PlannedRun(DEC_28, DEC_29, FULL, 42L),
            new PlannedRun(DEC_31, JAN_1, FULL, 42L)
        );
    }

    @Test
    void planKeepsPastApplicationAndCreatesOnlyUncoveredDays() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_28, JAN_1, FULL, 42L));
        final List<LinkedApplication> existing = List.of(new LinkedApplication(1L, DEC_28, DEC_29, FULL, 42L));

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_30);

        assertThat(plan.toCancel()).isEmpty();
        assertThat(plan.toCreate()).containsExactly(new PlannedRun(DEC_30, JAN_1, FULL, 42L));
    }

    @Test
    void planKeepsCreatedRemainderOfPastApplicationOnNextSync() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_28, JAN_1, FULL, 42L));
        final List<LinkedApplication> existing = List.of(
            new LinkedApplication(1L, DEC_28, DEC_29, FULL, 42L),
            new LinkedApplication(2L, DEC_30, JAN_1, FULL, 42L)
        );

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_30);

        assertThat(plan.toCancel()).isEmpty();
        assertThat(plan.toCreate()).isEmpty();
    }

    private static CompanyClosureEntry entry(Long vacationTypeId) {
        final CompanyClosurePeriod period = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(JANUARY, 2));
        final CompanyClosureVersion version = new CompanyClosureVersion(period, FULL, null, vacationTypeId);
        return new CompanyClosureEntry(1L, locale -> "name", Map.of(), List.of(version));
    }

    private static DayLength mondayToFriday(LocalDate date) {
        return date.getDayOfWeek() == SATURDAY || date.getDayOfWeek() == SUNDAY ? ZERO : FULL;
    }
}
