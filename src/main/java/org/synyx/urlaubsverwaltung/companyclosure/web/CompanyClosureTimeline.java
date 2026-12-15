package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.jspecify.annotations.Nullable;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeColor;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Change;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.ChangeKind;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Changes;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Occurrence;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Today;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Version;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import static java.util.Comparator.comparing;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toList;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

/**
 * The company closures from the point of view of time: the days they close and the changes of their versions, year by
 * year and the latest first, with today between the past and the coming entries.
 */
final class CompanyClosureTimeline {

    private CompanyClosureTimeline() {
    }

    /**
     * @param closures         the closures to show
     * @param from             the first year to show
     * @param to               the last year to show
     * @param vacationTypes    the absence types the versions may refer to, by id
     * @param versionsAsFields whether the versions become {@link Version} entries, whose fields the form renders,
     *                         instead of {@link Changes}
     * @return the years with at least one entry, the latest first
     */
    static List<CompanyClosureTimelineYear> of(List<CompanyClosureEntry> closures, Year from, Year to, LocalDate today,
                                               Map<Long, VacationType<?>> vacationTypes, Locale locale,
                                               boolean versionsAsFields) {

        final LocalDate first = from.atDay(1);
        final LocalDate last = to.atDay(to.length());

        final List<CompanyClosureTimelineEntry> entries = new ArrayList<>(occurrences(closures, first, last, today, vacationTypes, locale));
        if (versionsAsFields) {
            entries.addAll(versions(closures, first, last));
        } else {
            entries.addAll(changes(closures, first, last, today, vacationTypes, locale));
        }
        if (isWithin(today, first, last)) {
            entries.add(new Today(today));
        }

        final Comparator<CompanyClosureTimelineEntry> chronologically = comparing(CompanyClosureTimelineEntry::date)
            .thenComparing(CompanyClosureTimeline::rankOnTheSameDay);
        final Map<Integer, List<CompanyClosureTimelineEntry>> entriesByYear = entries.stream()
            .sorted(chronologically.reversed())
            .collect(groupingBy(CompanyClosureTimeline::yearOf, LinkedHashMap::new, toList()));
        return entriesByYear.entrySet().stream()
            .map(CompanyClosureTimeline::toYear)
            .toList();
    }

    private static CompanyClosureTimelineYear toYear(Map.Entry<Integer, List<CompanyClosureTimelineEntry>> entriesOfYear) {
        return new CompanyClosureTimelineYear(entriesOfYear.getKey(), entriesOfYear.getValue());
    }

    private static int yearOf(CompanyClosureTimelineEntry entry) {
        return entry.date().getYear();
    }

    /**
     * On the same day a change takes effect before today, and today comes before the days of a closure starting on it.
     */
    private static int rankOnTheSameDay(CompanyClosureTimelineEntry entry) {
        return switch (entry) {
            case Changes changes -> 0;
            case Version version -> 0;
            case Today today -> 1;
            case Occurrence occurrence -> 2;
        };
    }

    /**
     * Consecutive days of a closure that one version closes.
     */
    private record Run(CompanyClosureEntry closure, CompanyClosureVersion version, LocalDate start, LocalDate end) {

        Run until(LocalDate date) {
            return new Run(closure, version, start, date);
        }

        boolean overlaps(LocalDate first, LocalDate last) {
            return !end.isBefore(first) && !start.isAfter(last);
        }

        boolean isOver(LocalDate today) {
            return end.isBefore(today);
        }
    }

    private static List<Occurrence> occurrences(List<CompanyClosureEntry> closures, LocalDate first, LocalDate last,
                                                LocalDate today, Map<Long, VacationType<?>> vacationTypes, Locale locale) {

        return closures.stream()
            .map(closure -> runsOf(closure, first, last))
            .flatMap(List::stream)
            .map(run -> toOccurrence(run, today, vacationTypes, locale))
            .toList();
    }

    /**
     * @return the runs of the closure that have a day between first and last, also one that starts before first or
     * ends after last, e.g. a period over the new year
     */
    private static List<Run> runsOf(CompanyClosureEntry closure, LocalDate first, LocalDate last) {
        final List<Run> runs = new ArrayList<>();
        Run run = null;
        // a period is shorter than a year, so a run having a day between first and last starts and ends within a year
        for (LocalDate date = first.minusYears(1); !date.isAfter(last.plusYears(1)); date = date.plusDays(1)) {
            final CompanyClosureVersion version = closure.dayLengthOn(date) == ZERO ? null : closure.versionAt(date).orElse(null);
            if (run != null && run.version().equals(version) && run.end().plusDays(1).equals(date)) {
                run = run.until(date);
            } else {
                addIfOverlapping(run, first, last, runs);
                run = version == null ? null : new Run(closure, version, date, date);
            }
        }
        addIfOverlapping(run, first, last, runs);
        return runs;
    }

    private static void addIfOverlapping(@Nullable Run run, LocalDate first, LocalDate last, List<Run> runs) {
        if (run != null && run.overlaps(first, last)) {
            runs.add(run);
        }
    }

    private static Occurrence toOccurrence(Run run, LocalDate today,
                                           Map<Long, VacationType<?>> vacationTypes, Locale locale) {
        final CompanyClosureVersion version = run.version();
        final VacationType<?> vacationType = vacationTypeOf(version, vacationTypes);
        final String vacationTypeLabel = vacationType == null ? null : vacationType.getLabel(locale);
        final VacationTypeColor vacationTypeColor = vacationType == null ? null : vacationType.getColor();
        final boolean past = run.isOver(today);
        final boolean ongoing = !past && !run.start().isAfter(today);
        return new Occurrence(run.start(), run.end(), run.closure().id(), run.closure().name(locale), version.dayLength(),
            vacationTypeLabel, vacationTypeColor, past, ongoing);
    }

    private static List<Version> versions(List<CompanyClosureEntry> closures, LocalDate first, LocalDate last) {
        return closures.stream()
            .map(CompanyClosureEntry::versions)
            .flatMap(List::stream)
            .map(CompanyClosureVersion::validFrom)
            .filter(Objects::nonNull)
            .filter(validFrom -> isWithin(validFrom, first, last))
            .map(Version::new)
            .toList();
    }

    private static List<Changes> changes(List<CompanyClosureEntry> closures, LocalDate first, LocalDate last,
                                         LocalDate today, Map<Long, VacationType<?>> vacationTypes, Locale locale) {

        final Map<LocalDate, List<Change>> changesByDate = new TreeMap<>();
        for (CompanyClosureEntry closure : closures) {
            final List<CompanyClosureVersion> versions = closure.versions();
            for (int index = 0; index < versions.size(); index++) {
                final CompanyClosureVersion version = versions.get(index);
                final LocalDate validFrom = version.validFrom();
                final CompanyClosureVersion previous = index == 0 ? null : versions.get(index - 1);
                final Change change = validFrom == null ? null : change(closure, version, previous, vacationTypes, locale);
                if (change != null && isWithin(validFrom, first, last)) {
                    changesByDate.computeIfAbsent(validFrom, date -> new ArrayList<>()).add(change);
                }
            }
        }

        return changesByDate.entrySet().stream()
            .map(changesOfDate -> toChanges(changesOfDate, today))
            .toList();
    }

    private static Changes toChanges(Map.Entry<LocalDate, List<Change>> changesOfDate, LocalDate today) {
        final LocalDate date = changesOfDate.getKey();
        return new Changes(date, !date.isAfter(today), changesOfDate.getValue());
    }

    private static boolean isWithin(LocalDate date, LocalDate first, LocalDate last) {
        return !date.isBefore(first) && !date.isAfter(last);
    }

    /**
     * @return what the version changes compared to the previous one, {@code null} if it changes nothing
     */
    private static @Nullable Change change(CompanyClosureEntry closure, CompanyClosureVersion version,
                                           @Nullable CompanyClosureVersion previous,
                                           Map<Long, VacationType<?>> vacationTypes, Locale locale) {

        final String vacationTypeLabel = labelOf(vacationTypeOf(version, vacationTypes), locale);
        if (previous == null) {
            return new Change(closure.id(), closure.name(locale), ChangeKind.NEW, version.period(), null,
                version.dayLength(), null, false, vacationTypeLabel, null);
        }
        if (version.dayLength() == ZERO) {
            return previous.dayLength() == ZERO ? null : new Change(closure.id(), closure.name(locale),
                ChangeKind.DROPPED, version.period(), null, version.dayLength(), null, false, null, null);
        }

        final boolean periodChanged = !version.period().equals(previous.period());
        final boolean dayLengthChanged = version.dayLength() != previous.dayLength();
        final boolean typeChanged = !Objects.equals(version.vacationTypeId(), previous.vacationTypeId());
        if (!periodChanged && !dayLengthChanged && !typeChanged) {
            return null;
        }
        final DayLength previousDayLength = dayLengthChanged ? previous.dayLength() : null;
        final String previousVacationTypeLabel = labelOf(vacationTypeOf(previous, vacationTypes), locale);
        return new Change(closure.id(), closure.name(locale), ChangeKind.CHANGED, version.period(),
            periodChanged ? previous.period() : null, version.dayLength(), previousDayLength, typeChanged,
            vacationTypeLabel, previousVacationTypeLabel);
    }

    private static @Nullable VacationType<?> vacationTypeOf(CompanyClosureVersion version,
                                                            Map<Long, VacationType<?>> vacationTypes) {
        return version.vacationTypeId() == null ? null : vacationTypes.get(version.vacationTypeId());
    }

    private static @Nullable String labelOf(@Nullable VacationType<?> vacationType, Locale locale) {
        return vacationType == null ? null : vacationType.getLabel(locale);
    }
}
