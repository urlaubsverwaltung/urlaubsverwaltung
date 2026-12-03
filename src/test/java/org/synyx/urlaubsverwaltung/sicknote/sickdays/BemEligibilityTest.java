package org.synyx.urlaubsverwaltung.sicknote.sickdays;

import org.junit.jupiter.api.Test;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus;
import org.synyx.urlaubsverwaltung.sicknote.sicknotetype.SickNoteType;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTime;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.THURSDAY;
import static java.time.DayOfWeek.TUESDAY;
import static java.time.DayOfWeek.WEDNESDAY;
import static java.time.Month.APRIL;
import static java.time.Month.DECEMBER;
import static java.time.Month.FEBRUARY;
import static java.time.Month.JANUARY;
import static java.time.Month.JUNE;
import static java.time.Month.MARCH;
import static java.time.Month.MAY;
import static java.time.Month.NOVEMBER;
import static java.time.Month.OCTOBER;
import static java.time.Month.SEPTEMBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory.SICK_NOTE;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory.SICK_NOTE_CHILD;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.ACTIVE;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.CANCELLED;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.SUBMITTED;
import static org.synyx.urlaubsverwaltung.workingtime.FederalState.GERMANY_BADEN_WUERTTEMBERG;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation.WorkingTimeCalendarEntryType.NO_WORKDAY;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation.WorkingTimeCalendarEntryType.PUBLIC_HOLIDAY;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation.WorkingTimeCalendarEntryType.WORKDAY;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarFactory.workingTimeCalendar;

class BemEligibilityTest {

    private static final DateRange PERIOD = new DateRange(LocalDate.of(2025, DECEMBER, 1), LocalDate.of(2026, NOVEMBER, 30));
    private static final Set<DayOfWeek> MONDAY_TO_FRIDAY = Set.of(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
    private static final Set<DayOfWeek> MONDAY_TO_SATURDAY = Set.of(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY);
    private static final LocalDate GOOD_FRIDAY = LocalDate.of(2026, APRIL, 3);
    private static final LocalDate EASTER_MONDAY = LocalDate.of(2026, APRIL, 6);

    private final Person person = new Person("username", "last name", "first name", "email@example.org");

    private final WorkingTimeCalendar mondayToFriday = calendar(date -> MONDAY_TO_FRIDAY.contains(date.getDayOfWeek()) ? workday() : noWorkday());
    private final Map<DateRange, WorkingTime> mondayToFridayWorkingTime = Map.of(PERIOD, workingTime(PERIOD.startDate(), MONDAY_TO_FRIDAY));

    private final WorkingTimeCalendar mondayToSaturday = calendar(date -> MONDAY_TO_SATURDAY.contains(date.getDayOfWeek()) ? workday() : noWorkday());
    private final Map<DateRange, WorkingTime> mondayToSaturdayWorkingTime = Map.of(PERIOD, workingTime(PERIOD.startDate(), MONDAY_TO_SATURDAY));

    @Test
    void ensureEligibleWhenContinuouslySickForMoreThanFortyTwoCalendarDays() {

        // 43 calendar days
        final SickNote sickNote = sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, APRIL, 13), mondayToFriday);

        final BemEligibility actual = BemEligibility.of(List.of(sickNote), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isTrue();
        assertThat(actual.continuousCalendarDays()).isEqualTo(43);
        assertThat(actual.continuousSince()).isEqualTo(LocalDate.of(2026, APRIL, 13));
        assertThat(actual.since()).isEqualTo(LocalDate.of(2026, APRIL, 13));
    }

    @Test
    void ensureNotEligibleWhenContinuouslySickForFortyTwoCalendarDays() {

        // 42 calendar days, 30 work days
        final SickNote sickNote = sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, APRIL, 12), mondayToFriday);

        final BemEligibility actual = BemEligibility.of(List.of(sickNote), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isFalse();
        assertThat(actual.continuousCalendarDays()).isEqualTo(42);
        assertThat(actual.continuousSince()).isNull();
        assertThat(actual.repeatedWeeks()).isEqualByComparingTo("6");
        assertThat(actual.repeatedSince()).isNull();
        assertThat(actual.since()).isNull();
    }

    @Test
    void ensureContinuousIncapacityCountsPublicHolidaysWhichAreNoWorkDays() {

        final WorkingTimeCalendar withEaster = calendar(this::mondayToFridayWithEaster);

        // 43 calendar days but only 29 work days because of good friday and easter monday
        final SickNote sickNote = sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, APRIL, 13), withEaster);

        final BemEligibility actual = BemEligibility.of(List.of(sickNote), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isTrue();
        assertThat(actual.continuousSince()).isEqualTo(LocalDate.of(2026, APRIL, 13));
        assertThat(actual.repeatedWeeks()).isEqualByComparingTo("5.8");
        assertThat(actual.repeatedSince()).isNull();
    }

    @Test
    void ensureSickNotesSeparatedByAWeekendAreContinuous() {

        final SickNote untilFriday = sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, MARCH, 20), mondayToFriday);
        final SickNote fromMonday = sickNote(LocalDate.of(2026, MARCH, 23), LocalDate.of(2026, APRIL, 13), mondayToFriday);

        final BemEligibility actual = BemEligibility.of(List.of(fromMonday, untilFriday), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.continuousCalendarDays()).isEqualTo(43);
        assertThat(actual.continuousSince()).isEqualTo(LocalDate.of(2026, APRIL, 13));
    }

    @Test
    void ensureSickNotesSeparatedByPublicHolidaysAndAWeekendAreContinuous() {

        final WorkingTimeCalendar withEaster = calendar(this::mondayToFridayWithEaster);

        // good friday, the weekend and easter monday lie in between
        final SickNote untilThursday = sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, APRIL, 2), withEaster);
        final SickNote fromTuesday = sickNote(LocalDate.of(2026, APRIL, 7), LocalDate.of(2026, APRIL, 13), withEaster);

        final BemEligibility actual = BemEligibility.of(List.of(untilThursday, fromTuesday), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.continuousCalendarDays()).isEqualTo(43);
        assertThat(actual.continuousSince()).isEqualTo(LocalDate.of(2026, APRIL, 13));
    }

    @Test
    void ensureSickNotesSeparatedByAWorkDayAreNotContinuous() {

        // friday the 20th is a work day
        final SickNote untilThursday = sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, MARCH, 19), mondayToFriday);
        final SickNote fromMonday = sickNote(LocalDate.of(2026, MARCH, 23), LocalDate.of(2026, APRIL, 13), mondayToFriday);

        final BemEligibility actual = BemEligibility.of(List.of(untilThursday, fromMonday), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.continuousCalendarDays()).isEqualTo(22);
        assertThat(actual.continuousSince()).isNull();
    }

    @Test
    void ensureEligibleWhenRepeatedlySickForMoreThanThirtyWorkDaysInAFiveDayWeek() {

        final List<SickNote> sickNotes = thirtyWorkDaysAndOneMore();

        final BemEligibility actual = BemEligibility.of(sickNotes, mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isTrue();
        assertThat(actual.repeatedWeeks()).isEqualByComparingTo("6.2");
        assertThat(actual.repeatedSince()).isEqualTo(LocalDate.of(2026, OCTOBER, 5));
        assertThat(actual.continuousSince()).isNull();
        assertThat(actual.since()).isEqualTo(LocalDate.of(2026, OCTOBER, 5));
    }

    @Test
    void ensureNotEligibleWhenRepeatedlySickForThirtyWorkDaysInAFiveDayWeek() {

        final List<SickNote> sickNotes = thirtyWorkDaysAndOneMore().subList(0, 4);

        final BemEligibility actual = BemEligibility.of(sickNotes, mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isFalse();
        assertThat(actual.repeatedWeeks()).isEqualByComparingTo("6");
    }

    @Test
    void ensureNotEligibleWhenRepeatedlySickForThirtySixWorkDaysInASixDayWeek() {

        // 1/6 is stored slightly too large, 36 of them must still be six weeks and not more
        final List<SickNote> sickNotes = thirtySixWorkDaysAndOneMoreInASixDayWeek().subList(0, 1);

        final BemEligibility actual = BemEligibility.of(sickNotes, mondayToSaturdayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isFalse();
        assertThat(actual.repeatedWeeks()).isEqualByComparingTo("6");
    }

    @Test
    void ensureEligibleWhenRepeatedlySickForMoreThanThirtySixWorkDaysInASixDayWeek() {

        final List<SickNote> sickNotes = thirtySixWorkDaysAndOneMoreInASixDayWeek();

        final BemEligibility actual = BemEligibility.of(sickNotes, mondayToSaturdayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isTrue();
        assertThat(actual.repeatedSince()).isEqualTo(LocalDate.of(2026, MARCH, 2));
    }

    @Test
    void ensureHalfDaysCountHalf() {

        final SickNote morning = sickNote(LocalDate.of(2026, OCTOBER, 5), LocalDate.of(2026, OCTOBER, 5), MORNING, ACTIVE, SICK_NOTE, mondayToFriday);
        final List<SickNote> sickNotes = new ArrayList<>(thirtyWorkDaysAndOneMore().subList(0, 4));
        sickNotes.add(morning);

        final BemEligibility actual = BemEligibility.of(sickNotes, mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.repeatedWeeks()).isEqualByComparingTo("6.1");
        assertThat(actual.repeatedSince()).isEqualTo(LocalDate.of(2026, OCTOBER, 5));
    }

    @Test
    void ensureEachWorkDayIsWeightedWithTheWorkingTimeValidOnThatDay() {

        final LocalDate fiveDaysFrom = LocalDate.of(2026, JUNE, 1);
        final Set<DayOfWeek> mondayToWednesday = Set.of(MONDAY, TUESDAY, WEDNESDAY);
        final WorkingTimeCalendar calendar = calendar(date -> {
            final Set<DayOfWeek> workDays = date.isBefore(fiveDaysFrom) ? mondayToWednesday : MONDAY_TO_FRIDAY;
            return workDays.contains(date.getDayOfWeek()) ? workday() : noWorkday();
        });
        final Map<DateRange, WorkingTime> workingTimes = Map.of(
            new DateRange(PERIOD.startDate(), fiveDaysFrom.minusDays(1)), workingTime(PERIOD.startDate(), mondayToWednesday),
            new DateRange(fiveDaysFrom, PERIOD.endDate()), workingTime(fiveDaysFrom, MONDAY_TO_FRIDAY)
        );

        // 12 work days in a three day week = 4 weeks
        final SickNote threeDayWeek = sickNote(LocalDate.of(2026, JANUARY, 5), LocalDate.of(2026, JANUARY, 28), calendar);
        // 15 work days in a five day week = 3 weeks
        final SickNote fiveDayWeek = sickNote(LocalDate.of(2026, SEPTEMBER, 7), LocalDate.of(2026, SEPTEMBER, 25), calendar);

        final BemEligibility actual = BemEligibility.of(List.of(threeDayWeek, fiveDayWeek), workingTimes, PERIOD);

        assertThat(actual.repeatedWeeks()).isEqualByComparingTo("7");
        // the 11th work day in september exceeds the remaining two weeks
        assertThat(actual.repeatedSince()).isEqualTo(LocalDate.of(2026, SEPTEMBER, 21));
    }

    @Test
    void ensureSinceIsTheEarlierDayWhenBothConditionsAreMet() {

        final List<SickNote> sickNotes = new ArrayList<>(thirtyWorkDaysAndOneMore());
        sickNotes.add(sickNote(LocalDate.of(2026, OCTOBER, 12), LocalDate.of(2026, NOVEMBER, 23), mondayToFriday));

        final BemEligibility actual = BemEligibility.of(sickNotes, mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.continuousSince()).isEqualTo(LocalDate.of(2026, NOVEMBER, 23));
        assertThat(actual.repeatedSince()).isEqualTo(LocalDate.of(2026, OCTOBER, 5));
        assertThat(actual.since()).isEqualTo(LocalDate.of(2026, OCTOBER, 5));
    }

    @Test
    void ensureChildSickNotesAreIgnored() {

        final SickNote childSickNote = sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, APRIL, 13), FULL, ACTIVE, SICK_NOTE_CHILD, mondayToFriday);

        final BemEligibility actual = BemEligibility.of(List.of(childSickNote), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isFalse();
        assertThat(actual.continuousCalendarDays()).isZero();
        assertThat(actual.repeatedWeeks()).isEqualByComparingTo("0");
    }

    @Test
    void ensureSubmittedSickNotesCount() {

        final SickNote submitted = sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, APRIL, 13), FULL, SUBMITTED, SICK_NOTE, mondayToFriday);

        final BemEligibility actual = BemEligibility.of(List.of(submitted), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isTrue();
    }

    @Test
    void ensureCancelledSickNotesAreIgnored() {

        final SickNote cancelled = sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, APRIL, 13), FULL, CANCELLED, SICK_NOTE, mondayToFriday);

        final BemEligibility actual = BemEligibility.of(List.of(cancelled), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isFalse();
    }

    @Test
    void ensureOnlyTheDaysWithinThePeriodCount() {

        // 50 calendar days, 12 of them within the period
        final SickNote sickNote = sickNote(LocalDate.of(2025, OCTOBER, 24), LocalDate.of(2025, DECEMBER, 12), mondayToFriday);

        final BemEligibility actual = BemEligibility.of(List.of(sickNote), mondayToFridayWorkingTime, PERIOD);

        assertThat(actual.isEligible()).isFalse();
        assertThat(actual.continuousCalendarDays()).isEqualTo(12);
        assertThat(actual.repeatedWeeks()).isEqualByComparingTo("2");
    }

    private List<SickNote> thirtyWorkDaysAndOneMore() {
        return List.of(
            sickNote(LocalDate.of(2026, JANUARY, 5), LocalDate.of(2026, JANUARY, 9), mondayToFriday),
            sickNote(LocalDate.of(2026, FEBRUARY, 2), LocalDate.of(2026, FEBRUARY, 13), mondayToFriday),
            sickNote(LocalDate.of(2026, MAY, 4), LocalDate.of(2026, MAY, 15), mondayToFriday),
            sickNote(LocalDate.of(2026, SEPTEMBER, 7), LocalDate.of(2026, SEPTEMBER, 11), mondayToFriday),
            sickNote(LocalDate.of(2026, OCTOBER, 5), LocalDate.of(2026, OCTOBER, 5), mondayToFriday)
        );
    }

    private List<SickNote> thirtySixWorkDaysAndOneMoreInASixDayWeek() {
        return List.of(
            // 41 calendar days, not continuously sick for more than six weeks
            sickNote(LocalDate.of(2026, JANUARY, 5), LocalDate.of(2026, FEBRUARY, 14), mondayToSaturday),
            sickNote(LocalDate.of(2026, MARCH, 2), LocalDate.of(2026, MARCH, 2), mondayToSaturday)
        );
    }

    private WorkingDayInformation mondayToFridayWithEaster(LocalDate date) {
        if (date.equals(GOOD_FRIDAY) || date.equals(EASTER_MONDAY)) {
            return new WorkingDayInformation(ZERO, PUBLIC_HOLIDAY, PUBLIC_HOLIDAY);
        }
        return MONDAY_TO_FRIDAY.contains(date.getDayOfWeek()) ? workday() : noWorkday();
    }

    private SickNote sickNote(LocalDate start, LocalDate end, WorkingTimeCalendar calendar) {
        return sickNote(start, end, FULL, ACTIVE, SICK_NOTE, calendar);
    }

    private SickNote sickNote(LocalDate start, LocalDate end, DayLength dayLength, SickNoteStatus status,
                              SickNoteCategory category, WorkingTimeCalendar calendar) {
        final SickNoteType sickNoteType = new SickNoteType();
        sickNoteType.setCategory(category);
        return SickNote.builder()
            .person(person)
            .sickNoteType(sickNoteType)
            .startDate(start)
            .endDate(end)
            .dayLength(dayLength)
            .status(status)
            .workingTimeCalendar(calendar)
            .build();
    }

    private WorkingTime workingTime(LocalDate validFrom, Set<DayOfWeek> workDays) {
        final WorkingTime workingTime = new WorkingTime(person, validFrom, GERMANY_BADEN_WUERTTEMBERG, false);
        workingTime.setWorkingDays(List.copyOf(workDays), FULL);
        return workingTime;
    }

    private static WorkingTimeCalendar calendar(Function<LocalDate, WorkingDayInformation> provider) {
        return workingTimeCalendar(PERIOD, provider);
    }

    private static WorkingDayInformation workday() {
        return new WorkingDayInformation(FULL, WORKDAY, WORKDAY);
    }

    private static WorkingDayInformation noWorkday() {
        return new WorkingDayInformation(ZERO, NO_WORKDAY, NO_WORKDAY);
    }
}
