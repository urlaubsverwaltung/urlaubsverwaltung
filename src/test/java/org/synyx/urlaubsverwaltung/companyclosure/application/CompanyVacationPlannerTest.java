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
import java.util.function.Function;
import java.util.function.Predicate;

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
    private static final CompanyClosurePeriod PERIOD = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(JANUARY, 2));
    private static final LocalDate DEC_24 = LocalDate.of(2026, DECEMBER, 24);
    private static final LocalDate DEC_25 = LocalDate.of(2026, DECEMBER, 25);
    private static final LocalDate DEC_26 = LocalDate.of(2026, DECEMBER, 26);
    private static final LocalDate DEC_27 = LocalDate.of(2026, DECEMBER, 27);
    private static final LocalDate DEC_28 = LocalDate.of(2026, DECEMBER, 28);
    private static final LocalDate DEC_29 = LocalDate.of(2026, DECEMBER, 29);
    private static final LocalDate DEC_30 = LocalDate.of(2026, DECEMBER, 30);
    private static final LocalDate DEC_31 = LocalDate.of(2026, DECEMBER, 31);
    private static final LocalDate JAN_1 = LocalDate.of(2027, JANUARY, 1);
    private static final LocalDate JAN_2 = LocalDate.of(2027, JANUARY, 2);

    private static final Function<LocalDate, DayLength> FULL_WORKING_TIME = CompanyVacationPlannerTest::mondayToFriday;
    private static final Function<LocalDate, DayLength> NOTHING_COVERED = date -> ZERO;
    private static final Predicate<LocalDate> NOTHING_EXCEPTED = date -> false;

    @Test
    void fullWeekGivesOneRunOverWholePeriodWithWeekendsAtItsEnds() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, NOTHING_COVERED, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(new PlannedRun(DEC_27, JAN_2, FULL, 42L));
    }

    @Test
    void publicHolidayInsideDoesNotBreakRun() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, CompanyVacationPlannerTest::holidayOnDec29, NOTHING_COVERED, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(new PlannedRun(DEC_27, JAN_2, FULL, 42L));
    }

    @Test
    void publicHolidayAtTheEndBelongsToRun() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, CompanyVacationPlannerTest::holidayOnJan1, NOTHING_COVERED, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(new PlannedRun(DEC_27, JAN_2, FULL, 42L));
    }

    @Test
    void runEndsOnLastWantedDay() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, CompanyVacationPlannerTest::fullDayCoveredFromJan1, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(new PlannedRun(DEC_27, DEC_31, FULL, 42L));
    }

    @Test
    void runTakesNoCoveredNonWorkDay() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, CompanyVacationPlannerTest::fullDayCoveredOnDec27, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(new PlannedRun(DEC_28, JAN_2, FULL, 42L));
    }

    @Test
    void nonWorkDaysWithoutWantedWorkDayGiveNoRun() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, CompanyVacationPlannerTest::mondayToFriday, NOTHING_EXCEPTED);

        assertThat(runs).isEmpty();
    }

    @Test
    void halfDayRunTakesNoNonWorkDay() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, CompanyVacationPlannerTest::morningWorkOnJan1, NOTHING_COVERED, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_27, DEC_31, FULL, 42L),
            new PlannedRun(JAN_1, JAN_1, MORNING, 42L)
        );
    }

    @Test
    void changedTypeSplitsRun() {
        final CompanyClosureVersion type42 = new CompanyClosureVersion(PERIOD, FULL, null, 42L);
        final CompanyClosureVersion type43 = new CompanyClosureVersion(PERIOD, FULL, DEC_30, 43L);
        final CompanyClosureEntry entry = new CompanyClosureEntry(1L, locale -> "name", Map.of(), List.of(type42, type43));

        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry, FROM, TO, FULL_WORKING_TIME, NOTHING_COVERED, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_27, DEC_29, FULL, 42L),
            new PlannedRun(DEC_30, JAN_2, FULL, 43L)
        );
    }

    @Test
    void typeChangedOnWeekendGivesItsNonWorkDaysToTheNextRun() {
        final CompanyClosurePeriod period = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 31));
        final CompanyClosureVersion type42 = new CompanyClosureVersion(period, FULL, null, 42L);
        final CompanyClosureVersion type43 = new CompanyClosureVersion(period, FULL, DEC_26, 43L);
        final CompanyClosureEntry entry = new CompanyClosureEntry(1L, locale -> "name", Map.of(), List.of(type42, type43));

        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry, DEC_24, DEC_31, FULL_WORKING_TIME, NOTHING_COVERED, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_24, DEC_25, FULL, 42L),
            new PlannedRun(DEC_26, DEC_31, FULL, 43L)
        );
    }

    @Test
    void ownFullDayInsideSplitsRun() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, CompanyVacationPlannerTest::fullDayCoveredOnDec30, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_27, DEC_29, FULL, 42L),
            new PlannedRun(DEC_31, JAN_2, FULL, 42L)
        );
    }

    @Test
    void ownMorningLeavesNoonOfFullClosureDay() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, CompanyVacationPlannerTest::morningCoveredOnDec30, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_27, DEC_29, FULL, 42L),
            new PlannedRun(DEC_30, DEC_30, NOON, 42L),
            new PlannedRun(DEC_31, JAN_2, FULL, 42L)
        );
    }

    @Test
    void halfDayWorkingTimeOfFullClosureDayGivesSingleHalfDayRun() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, CompanyVacationPlannerTest::morningWorkOnDec30, NOTHING_COVERED, NOTHING_EXCEPTED);

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_27, DEC_29, FULL, 42L),
            new PlannedRun(DEC_30, DEC_30, MORNING, 42L),
            new PlannedRun(DEC_31, JAN_2, FULL, 42L)
        );
    }

    @Test
    void exceptedDaysAreNotWanted() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, NOTHING_COVERED, date -> !date.isBefore(DEC_30));

        assertThat(runs).containsExactly(new PlannedRun(DEC_27, DEC_29, FULL, 42L));
    }

    @Test
    void exceptedWorkDayEndsRun() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(42L), FROM, TO, FULL_WORKING_TIME, NOTHING_COVERED, DEC_30::equals);

        assertThat(runs).containsExactly(
            new PlannedRun(DEC_27, DEC_29, FULL, 42L),
            new PlannedRun(DEC_31, JAN_2, FULL, 42L)
        );
    }

    @Test
    void untypedVersionWantsNothing() {
        final List<PlannedRun> runs = CompanyVacationPlanner.wantedRuns(entry(null), FROM, TO, FULL_WORKING_TIME, NOTHING_COVERED, NOTHING_EXCEPTED);

        assertThat(runs).isEmpty();
    }

    @Test
    void planKeepsMatchingApplication() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_28, JAN_1, FULL, 42L));
        final List<LinkedApplication> existing = List.of(new LinkedApplication(1L, DEC_28, JAN_1, FULL, 42L));

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, LocalDate.of(2026, DECEMBER, 3), FULL_WORKING_TIME);

        assertThat(plan.toCancel()).isEmpty();
        assertThat(plan.toCreate()).isEmpty();
    }

    @Test
    void planCancelsFutureMismatch() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_28, DEC_30, FULL, 42L));
        final List<LinkedApplication> existing = List.of(new LinkedApplication(1L, DEC_28, JAN_1, FULL, 42L));

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, LocalDate.of(2026, DECEMBER, 3), FULL_WORKING_TIME);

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

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_30, FULL_WORKING_TIME);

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

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_30, FULL_WORKING_TIME);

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

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_30, FULL_WORKING_TIME);

        assertThat(plan.toCancel()).isEmpty();
        assertThat(plan.toCreate()).isEmpty();
    }

    @Test
    void planCreatesRemainderStartingOnWeekend() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_24, DEC_31, FULL, 42L));
        final List<LinkedApplication> existing = List.of(new LinkedApplication(1L, DEC_24, DEC_25, FULL, 42L));

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_26, FULL_WORKING_TIME);

        assertThat(plan.toCancel()).isEmpty();
        assertThat(plan.toCreate()).containsExactly(new PlannedRun(DEC_26, DEC_31, FULL, 42L));
    }

    @Test
    void planKeepsRemainderStartingOnWeekendOnNextSync() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_24, DEC_31, FULL, 42L));
        final List<LinkedApplication> existing = List.of(
            new LinkedApplication(1L, DEC_24, DEC_25, FULL, 42L),
            new LinkedApplication(2L, DEC_26, DEC_31, FULL, 42L)
        );

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_26, FULL_WORKING_TIME);

        assertThat(plan.toCancel()).isEmpty();
        assertThat(plan.toCreate()).isEmpty();
    }

    @Test
    void planKeepsNonWorkDaysOfRecreatedPartOfRunningApplication() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_28, JAN_1, FULL, 42L));
        final List<LinkedApplication> existing = List.of(new LinkedApplication(1L, DEC_24, JAN_1, FULL, 43L));

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_28, FULL_WORKING_TIME);

        assertThat(plan.toCancel()).containsExactly(1L);
        assertThat(plan.toCreate()).containsExactly(
            new PlannedRun(DEC_24, DEC_27, FULL, 43L),
            new PlannedRun(DEC_28, JAN_1, FULL, 42L)
        );
    }

    @Test
    void planCreatesNoRemainderWithoutWorkDay() {
        final List<PlannedRun> wanted = List.of(new PlannedRun(DEC_24, DEC_27, FULL, 42L));
        final List<LinkedApplication> existing = List.of(new LinkedApplication(1L, DEC_24, DEC_25, FULL, 42L));

        final Plan plan = CompanyVacationPlanner.plan(wanted, existing, DEC_26, FULL_WORKING_TIME);

        assertThat(plan.toCancel()).isEmpty();
        assertThat(plan.toCreate()).isEmpty();
    }

    private static CompanyClosureEntry entry(Long vacationTypeId) {
        final CompanyClosureVersion version = new CompanyClosureVersion(PERIOD, FULL, null, vacationTypeId);
        return new CompanyClosureEntry(1L, locale -> "name", Map.of(), List.of(version));
    }

    private static DayLength holidayOnDec29(LocalDate date) {
        return date.equals(DEC_29) ? ZERO : mondayToFriday(date);
    }

    private static DayLength holidayOnJan1(LocalDate date) {
        return date.equals(JAN_1) ? ZERO : mondayToFriday(date);
    }

    private static DayLength morningWorkOnDec30(LocalDate date) {
        return date.equals(DEC_30) ? MORNING : mondayToFriday(date);
    }

    private static DayLength morningWorkOnJan1(LocalDate date) {
        return date.equals(JAN_1) ? MORNING : mondayToFriday(date);
    }

    private static DayLength fullDayCoveredOnDec27(LocalDate date) {
        return date.equals(DEC_27) ? FULL : ZERO;
    }

    private static DayLength fullDayCoveredFromJan1(LocalDate date) {
        return date.isBefore(JAN_1) ? ZERO : FULL;
    }

    private static DayLength fullDayCoveredOnDec30(LocalDate date) {
        return date.equals(DEC_30) ? FULL : ZERO;
    }

    private static DayLength morningCoveredOnDec30(LocalDate date) {
        return date.equals(DEC_30) ? MORNING : ZERO;
    }

    private static DayLength mondayToFriday(LocalDate date) {
        return date.getDayOfWeek() == SATURDAY || date.getDayOfWeek() == SUNDAY ? ZERO : FULL;
    }
}
