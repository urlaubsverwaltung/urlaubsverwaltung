package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

/**
 * Computes the company vacation applications a person needs for a company closure with an absence type, and the
 * changes to their existing linked applications to get there.
 */
final class CompanyVacationPlanner {

    record PlannedRun(LocalDate start, LocalDate end, DayLength dayLength, Long vacationTypeId) {
    }

    record LinkedApplication(Long id, LocalDate start, LocalDate end, DayLength dayLength, Long vacationTypeId) {
    }

    record Plan(List<Long> toCancel, List<PlannedRun> toCreate) {
    }

    private CompanyVacationPlanner() {
    }

    /**
     * @param workDayLength           working time of the person, {@link DayLength#ZERO} on non-work days and public holidays
     * @param coveredDayLength        portion of the day covered by the person's own applications and sick notes
     * @param exceptedOccurrenceYears occurrences of the closure the person got an exception for
     * @return maximal runs of wanted days with the same day length, type and occurrence year. Non-work days do not break
     * a run, a full-day run also takes the non-work days before and after it the closure closes in full, a half-day run
     * is a single day.
     */
    static List<PlannedRun> wantedRuns(CompanyClosureEntry entry, LocalDate from, LocalDate to,
                                       Function<LocalDate, DayLength> workDayLength,
                                       Function<LocalDate, DayLength> coveredDayLength,
                                       Set<Integer> exceptedOccurrenceYears) {

        final List<PlannedRun> runs = new ArrayList<>();
        boolean runOpen = false;
        int runOccurrenceYear = 0;
        // non-work days directly before the date the closure closes in full, a run starting next takes them
        PlannedRun nonWorkDays = null;

        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            final DayLength workDay = workDayLength.apply(date);
            final DayLength covered = coveredDayLength.apply(date);
            final PlannedRun last = runOpen ? runs.getLast() : null;

            if (workDay == ZERO) {
                // a non-work day keeps the run open
                if (wantedDayLength(entry, date, FULL, covered, exceptedOccurrenceYears) != FULL) {
                    nonWorkDays = null;
                    continue;
                }
                final Long vacationTypeId = entry.vacationTypeIdOn(date).orElseThrow();
                final int occurrenceYear = entry.occurrenceYear(date);
                if (last != null && last.end().equals(date.minusDays(1)) && last.vacationTypeId().equals(vacationTypeId) && runOccurrenceYear == occurrenceYear) {
                    runs.set(runs.size() - 1, new PlannedRun(last.start(), date, FULL, vacationTypeId));
                } else if (nonWorkDays != null && nonWorkDays.vacationTypeId().equals(vacationTypeId) && entry.occurrenceYear(nonWorkDays.start()) == occurrenceYear) {
                    nonWorkDays = new PlannedRun(nonWorkDays.start(), date, FULL, vacationTypeId);
                } else {
                    nonWorkDays = new PlannedRun(date, date, FULL, vacationTypeId);
                }
                continue;
            }

            final DayLength wanted = wantedDayLength(entry, date, workDay, covered, exceptedOccurrenceYears);
            if (wanted == ZERO) {
                // an unwanted work day ends the run
                runOpen = false;
                nonWorkDays = null;
                continue;
            }

            final Long vacationTypeId = entry.vacationTypeIdOn(date).orElseThrow();
            final int occurrenceYear = entry.occurrenceYear(date);
            if (last != null && last.dayLength() == wanted && last.vacationTypeId().equals(vacationTypeId) && runOccurrenceYear == occurrenceYear) {
                runs.set(runs.size() - 1, new PlannedRun(last.start(), date, wanted, vacationTypeId));
            } else {
                final boolean takesNonWorkDays = wanted == FULL && nonWorkDays != null && nonWorkDays.vacationTypeId().equals(vacationTypeId)
                    && entry.occurrenceYear(nonWorkDays.start()) == occurrenceYear;
                runs.add(new PlannedRun(takesNonWorkDays ? nonWorkDays.start() : date, date, wanted, vacationTypeId));
                runOccurrenceYear = occurrenceYear;
            }
            runOpen = !wanted.isHalfDay();
            nonWorkDays = null;
        }

        return runs;
    }

    /**
     * Keeps applications that end before {@code cancelFrom} and those that match a wanted run, cancels the others and
     * recreates the days before {@code cancelFrom} of a cancelled running one. The wanted days no kept or recreated
     * application covers are created. A created part without work days is not created.
     *
     * @param workDayLength working time of the person, {@link DayLength#ZERO} on non-work days and public holidays
     */
    static Plan plan(List<PlannedRun> wanted, List<LinkedApplication> existing, LocalDate cancelFrom,
                     Function<LocalDate, DayLength> workDayLength) {

        final List<PlannedRun> past = existing.stream()
            .filter(application -> application.end().isBefore(cancelFrom))
            .map(CompanyVacationPlanner::asRun)
            .toList();
        // matched against the remainder of the wanted runs, so a remainder created next to a past application is kept
        final List<PlannedRun> missing = new ArrayList<>(uncoveredWorkDays(wanted, past, workDayLength));

        final List<Long> toCancel = new ArrayList<>();
        final List<PlannedRun> recreated = new ArrayList<>();
        for (LinkedApplication application : existing) {
            if (!application.end().isBefore(cancelFrom) && !missing.remove(asRun(application))) {
                toCancel.add(application.id());
                if (application.start().isBefore(cancelFrom)) {
                    final PlannedRun daysBefore = new PlannedRun(application.start(), cancelFrom.minusDays(1), application.dayLength(), application.vacationTypeId());
                    withWorkDay(daysBefore, workDayLength).ifPresent(recreated::add);
                }
            }
        }

        final List<PlannedRun> toCreate = new ArrayList<>(recreated);
        toCreate.addAll(uncoveredWorkDays(missing, recreated, workDayLength));
        return new Plan(toCancel, toCreate);
    }

    private static DayLength wantedDayLength(CompanyClosureEntry entry, LocalDate date, DayLength workDay,
                                             DayLength covered, Set<Integer> exceptedOccurrenceYears) {
        final Optional<Long> vacationTypeId = entry.vacationTypeIdOn(date);
        if (vacationTypeId.isEmpty() || exceptedOccurrenceYears.contains(entry.occurrenceYear(date))) {
            return ZERO;
        }
        return minus(intersection(entry.dayLengthOn(date), workDay), covered);
    }

    private static DayLength intersection(DayLength a, DayLength b) {
        return ofHalves(a.covers(MORNING) && b.covers(MORNING), a.covers(NOON) && b.covers(NOON));
    }

    private static DayLength minus(DayLength a, DayLength b) {
        return ofHalves(a.covers(MORNING) && !b.covers(MORNING), a.covers(NOON) && !b.covers(NOON));
    }

    private static DayLength ofHalves(boolean morning, boolean noon) {
        if (morning && noon) {
            return FULL;
        }
        if (morning) {
            return MORNING;
        }
        return noon ? NOON : ZERO;
    }

    /**
     * @return the segments of the runs whose days are in none of the taken ranges and that have a work day
     */
    private static List<PlannedRun> uncoveredWorkDays(List<PlannedRun> runs, List<PlannedRun> taken,
                                                      Function<LocalDate, DayLength> workDayLength) {
        return uncovered(runs, taken).stream()
            .flatMap(segment -> withWorkDay(segment, workDayLength).stream())
            .toList();
    }

    /**
     * @return the part, empty if it has no work day
     */
    private static Optional<PlannedRun> withWorkDay(PlannedRun part, Function<LocalDate, DayLength> workDayLength) {
        final boolean hasWorkDay = part.start().datesUntil(part.end().plusDays(1)).anyMatch(date -> workDayLength.apply(date) != ZERO);
        return hasWorkDay ? Optional.of(part) : Optional.empty();
    }

    /**
     * @return the segments of the runs whose days are in none of the taken ranges
     */
    private static List<PlannedRun> uncovered(List<PlannedRun> runs, List<PlannedRun> taken) {
        final List<PlannedRun> segments = new ArrayList<>();
        for (PlannedRun run : runs) {
            boolean segmentOpen = false;
            for (LocalDate date = run.start(); !date.isAfter(run.end()); date = date.plusDays(1)) {
                if (isTaken(date, taken)) {
                    segmentOpen = false;
                } else if (segmentOpen) {
                    segments.set(segments.size() - 1, new PlannedRun(segments.getLast().start(), date, run.dayLength(), run.vacationTypeId()));
                } else {
                    segments.add(new PlannedRun(date, date, run.dayLength(), run.vacationTypeId()));
                    segmentOpen = true;
                }
            }
        }
        return segments;
    }

    private static boolean isTaken(LocalDate date, List<PlannedRun> taken) {
        return taken.stream().anyMatch(range -> includes(range, date));
    }

    private static boolean includes(PlannedRun range, LocalDate date) {
        return !date.isBefore(range.start()) && !date.isAfter(range.end());
    }

    private static PlannedRun asRun(LinkedApplication application) {
        return new PlannedRun(application.start(), application.end(), application.dayLength(), application.vacationTypeId());
    }
}
