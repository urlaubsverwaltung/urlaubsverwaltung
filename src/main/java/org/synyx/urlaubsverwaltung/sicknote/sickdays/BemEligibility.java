package org.synyx.urlaubsverwaltung.sicknote.sickdays;

import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTime;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.math.BigDecimal.ZERO;
import static java.math.MathContext.DECIMAL64;
import static java.math.RoundingMode.HALF_UP;
import static java.util.Comparator.comparing;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory.SICK_NOTE;

/**
 * Whether a person is eligible for a BEM (Betriebliches Eingliederungsmanagement, § 167 Abs. 2 SGB IX): the person has
 * been unable to work for more than six weeks within a period, either continuously or repeatedly.
 * <ul>
 *     <li>Continuously: sick notes, without days with work obligation between them, cover more than 42 calendar days.</li>
 *     <li>Repeatedly: the sick work days add up to more than six weeks, each work day weighted with the work days per
 *     week of the working time valid on that day, e.g. 30 work days are six weeks in a five day week.</li>
 * </ul>
 * Only active sick notes of the category {@link org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCategory#SICK_NOTE}
 * count, and only their days within the period.
 *
 * @param continuousCalendarDays calendar days of the longest continuous incapacity
 * @param continuousSince        day on which a continuous incapacity exceeded 42 calendar days, {@code null} if none did
 * @param repeatedWeeks          weeks of incapacity
 * @param repeatedSince          day on which the weeks of incapacity exceeded six, {@code null} if they did not
 */
public record BemEligibility(long continuousCalendarDays, LocalDate continuousSince, BigDecimal repeatedWeeks, LocalDate repeatedSince) {

    private static final long SIX_WEEKS_IN_CALENDAR_DAYS = 42;
    private static final BigDecimal SIX_WEEKS = BigDecimal.valueOf(6);
    // weights like 1/6 or 1/7 are stored slightly too large, the rounding drops the error of their sum
    private static final int WEEKS_SCALE = 6;

    public boolean isEligible() {
        return since() != null;
    }

    /**
     * @return the earlier day of {@link #continuousSince()} and {@link #repeatedSince()}, {@code null} if not eligible
     */
    public LocalDate since() {
        if (continuousSince == null) {
            return repeatedSince;
        }
        if (repeatedSince == null || continuousSince.isBefore(repeatedSince)) {
            return continuousSince;
        }
        return repeatedSince;
    }

    /**
     * @param sickNotes    of one person, with their {@link WorkingTimeCalendar} covering the period
     * @param workingTimes of the person within the period
     * @param period       the days to consider
     * @return the eligibility of the person within the period
     */
    static BemEligibility of(List<SickNote> sickNotes, Map<DateRange, WorkingTime> workingTimes, DateRange period) {

        final List<SickNote> relevantSickNotes = sickNotes.stream()
            .filter(SickNote::isActive)
            .filter(sickNote -> sickNote.getSickNoteType().isOfCategory(SICK_NOTE))
            .sorted(comparing(SickNote::getStartDate))
            .toList();

        final List<DateRange> continuousIncapacities = continuousIncapacities(relevantSickNotes, period);
        final long continuousCalendarDays = continuousIncapacities.stream()
            .mapToLong(BemEligibility::calendarDays)
            .max()
            .orElse(0);
        final LocalDate continuousSince = continuousIncapacities.stream()
            .filter(incapacity -> calendarDays(incapacity) > SIX_WEEKS_IN_CALENDAR_DAYS)
            .findFirst()
            .map(incapacity -> incapacity.startDate().plusDays(SIX_WEEKS_IN_CALENDAR_DAYS))
            .orElse(null);

        BigDecimal repeatedWeeks = ZERO;
        LocalDate repeatedSince = null;
        for (SickNote sickNote : relevantSickNotes) {
            final List<LocalDate> days = daysWithinPeriod(sickNote, period).stream().flatMap(DateRange::stream).toList();
            for (LocalDate date : days) {
                repeatedWeeks = repeatedWeeks.add(weeks(sickNote, date, workingTimes));
                if (repeatedSince == null && rounded(repeatedWeeks).compareTo(SIX_WEEKS) > 0) {
                    repeatedSince = date;
                }
            }
        }

        return new BemEligibility(continuousCalendarDays, continuousSince, rounded(repeatedWeeks), repeatedSince);
    }

    private static List<DateRange> continuousIncapacities(List<SickNote> sickNotesByStartDate, DateRange period) {

        final List<DateRange> incapacities = new ArrayList<>();

        for (SickNote sickNote : sickNotesByStartDate) {
            final Optional<DateRange> maybeDays = daysWithinPeriod(sickNote, period);
            if (maybeDays.isPresent()) {
                final DateRange days = maybeDays.get();
                if (!incapacities.isEmpty() && continues(incapacities.getLast(), days, sickNote.getWorkingTimeCalendar())) {
                    final DateRange previous = incapacities.removeLast();
                    final LocalDate endDate = previous.endDate().isAfter(days.endDate()) ? previous.endDate() : days.endDate();
                    incapacities.add(new DateRange(previous.startDate(), endDate));
                } else {
                    incapacities.add(days);
                }
            }
        }

        return incapacities;
    }

    private static boolean continues(DateRange incapacity, DateRange next, WorkingTimeCalendar workingTimeCalendar) {
        // empty when they overlap or abut
        final Optional<DateRange> gap = incapacity.gap(next);
        return gap.isEmpty() || gap.get().stream().allMatch(date -> isWithoutWorkObligation(date, workingTimeCalendar));
    }

    private static boolean isWithoutWorkObligation(LocalDate date, WorkingTimeCalendar workingTimeCalendar) {
        return workingTimeCalendar != null && workingTimeCalendar.workingTimeDayLength(date).filter(DayLength::isZero).isPresent();
    }

    private static BigDecimal weeks(SickNote sickNote, LocalDate date, Map<DateRange, WorkingTime> workingTimes) {
        final BigDecimal workDays = sickNote.getWorkDays(date, date);
        final BigDecimal workDaysPerWeek = workDaysPerWeek(date, workingTimes);
        if (workDays.signum() == 0 || workDaysPerWeek.signum() == 0) {
            return ZERO;
        }
        return workDays.divide(workDaysPerWeek, DECIMAL64);
    }

    private static BigDecimal workDaysPerWeek(LocalDate date, Map<DateRange, WorkingTime> workingTimes) {
        return workingTimes.entrySet().stream()
            .filter(entry -> isWithin(date, entry.getKey()))
            .findFirst()
            .map(entry -> workDaysPerWeek(entry.getValue()))
            .orElse(ZERO);
    }

    private static BigDecimal workDaysPerWeek(WorkingTime workingTime) {
        BigDecimal workDays = ZERO;
        for (DayOfWeek dayOfWeek : DayOfWeek.values()) {
            workDays = workDays.add(workingTime.getDayLengthForWeekDay(dayOfWeek).getDuration());
        }
        return workDays;
    }

    private static boolean isWithin(LocalDate date, DateRange dateRange) {
        return !date.isBefore(dateRange.startDate()) && !date.isAfter(dateRange.endDate());
    }

    private static Optional<DateRange> daysWithinPeriod(SickNote sickNote, DateRange period) {
        return period.overlap(new DateRange(sickNote.getStartDate(), sickNote.getEndDate()));
    }

    private static long calendarDays(DateRange dateRange) {
        return dateRange.duration().toDays();
    }

    private static BigDecimal rounded(BigDecimal weeks) {
        return weeks.setScale(WEEKS_SCALE, HALF_UP);
    }
}
