package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.jspecify.annotations.Nullable;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeColor;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureExclusion;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Change;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.ChangeKind;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Changes;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Occurrence;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Today;
import org.synyx.urlaubsverwaltung.companyclosure.web.CompanyClosureTimelineEntry.Version;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.PersonId;

import java.text.Collator;
import java.time.LocalDate;
import java.time.MonthDay;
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
 * The company closures from the point of view of time: the days they close, the changes of their versions and of their
 * excluded persons, year by year and the latest first, with today between the past and the coming entries.
 */
final class CompanyClosureTimeline {

    private CompanyClosureTimeline() {
    }

    /**
     * @param closures         the closures to show
     * @param from             the first year to show
     * @param to               the last year to show
     * @param vacationTypes    the absence types the versions may refer to, by id
     * @param personNames      the names of the excluded persons, by id
     * @param versionsAsFields whether the versions become {@link Version} entries, whose fields the form renders,
     *                         instead of {@link Changes}
     * @return the years with at least one entry, the latest first
     */
    static List<CompanyClosureTimelineYear> of(List<CompanyClosureEntry> closures, Year from, Year to, LocalDate today,
                                               Map<Long, VacationType<?>> vacationTypes,
                                               Map<PersonId, String> personNames, Locale locale,
                                               boolean versionsAsFields) {

        final DateRange shown = new DateRange(from.atDay(1), to.atDay(to.length()));

        final List<CompanyClosureTimelineEntry> entries = new ArrayList<>(occurrences(closures, shown, today, vacationTypes, locale));
        if (versionsAsFields) {
            entries.addAll(versions(closures, shown));
        } else {
            entries.addAll(changes(closures, shown, today, vacationTypes, personNames, locale));
        }
        if (isWithin(today, shown)) {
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
            case Changes _, Version _ -> 0;
            case Today _ -> 1;
            case Occurrence _ -> 2;
        };
    }

    /**
     * Consecutive days of a closure that one version closes.
     */
    private record Run(CompanyClosureEntry closure, CompanyClosureVersion version, LocalDate start, LocalDate end) {

        Run until(LocalDate date) {
            return new Run(closure, version, start, date);
        }

        boolean overlaps(DateRange dateRange) {
            return new DateRange(start, end).isOverlapping(dateRange);
        }

        boolean isOver(LocalDate today) {
            return end.isBefore(today);
        }
    }

    private static List<Occurrence> occurrences(List<CompanyClosureEntry> closures, DateRange shown, LocalDate today,
                                                Map<Long, VacationType<?>> vacationTypes, Locale locale) {

        return closures.stream()
            .map(closure -> runsOf(closure, shown))
            .flatMap(List::stream)
            .map(run -> toOccurrence(run, today, vacationTypes, locale))
            .toList();
    }

    /**
     * @return the runs of the closure that have a day in the shown range, also one that starts before or ends after it,
     * e.g. a period over the new year
     */
    private static List<Run> runsOf(CompanyClosureEntry closure, DateRange shown) {
        final List<Run> runs = new ArrayList<>();
        Run run = null;
        // a run ends at the latest before its period starts again, so a run having a day in the shown range starts and
        // ends within a year of it, also for a period closing the whole year
        final DateRange searched = new DateRange(shown.startDate().minusYears(1), shown.endDate().plusYears(1));
        for (LocalDate date : searched) {
            final CompanyClosureVersion version = closure.dayLengthOn(date) == ZERO ? null : closure.versionAt(date).orElse(null);
            if (run != null && run.version().equals(version) && run.end().plusDays(1).equals(date)
                && !MonthDay.from(date).equals(version.period().start())) {
                run = run.until(date);
            } else {
                addIfOverlapping(run, shown, runs);
                run = version == null ? null : new Run(closure, version, date, date);
            }
        }
        addIfOverlapping(run, shown, runs);
        return runs;
    }

    private static void addIfOverlapping(@Nullable Run run, DateRange shown, List<Run> runs) {
        if (run != null && run.overlaps(shown)) {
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

    private static List<Version> versions(List<CompanyClosureEntry> closures, DateRange shown) {
        return closures.stream()
            .map(CompanyClosureEntry::validFroms)
            .flatMap(List::stream)
            .filter(validFrom -> isWithin(validFrom, shown))
            .map(Version::new)
            .toList();
    }

    private static List<Changes> changes(List<CompanyClosureEntry> closures, DateRange shown, LocalDate today,
                                         Map<Long, VacationType<?>> vacationTypes,
                                         Map<PersonId, String> personNames, Locale locale) {

        final Map<LocalDate, List<Change>> changesByDate = new TreeMap<>();
        for (CompanyClosureEntry closure : closures) {
            final List<CompanyClosureVersion> versions = closure.versions();
            for (int index = 0; index < versions.size(); index++) {
                final CompanyClosureVersion version = versions.get(index);
                final LocalDate validFrom = version.validFrom();
                final CompanyClosureVersion previous = index == 0 ? null : versions.get(index - 1);
                final Change change = validFrom == null ? null : change(closure, version, previous, vacationTypes, locale);
                if (change != null && isWithin(validFrom, shown)) {
                    changesByDate.computeIfAbsent(validFrom, date -> new ArrayList<>()).add(change);
                }
            }
            exclusionChanges(closure, personNames, locale).forEach((date, changes) -> {
                if (isWithin(date, shown)) {
                    changesByDate.computeIfAbsent(date, _ -> new ArrayList<>()).addAll(changes);
                }
            });
        }

        return changesByDate.entrySet().stream()
            .map(changesOfDate -> toChanges(changesOfDate, today))
            .toList();
    }

    /**
     * A person is excluded from the first day of the exclusion on and included again the day after its last day.
     *
     * @return the changes of the excluded persons of the closure by the day they take effect, on one day the excluded
     * persons before the ones included again
     */
    private static Map<LocalDate, List<Change>> exclusionChanges(CompanyClosureEntry closure,
                                                                 Map<PersonId, String> personNames, Locale locale) {
        final Map<LocalDate, List<String>> excludedByDate = new TreeMap<>();
        final Map<LocalDate, List<String>> includedByDate = new TreeMap<>();
        for (CompanyClosureExclusion exclusion : closure.exclusions()) {
            final String personName = personNames.get(exclusion.personId());
            if (personName == null) {
                continue;
            }
            excludedByDate.computeIfAbsent(exclusion.from(), _ -> new ArrayList<>()).add(personName);
            if (exclusion.until() != null) {
                includedByDate.computeIfAbsent(exclusion.until().plusDays(1), _ -> new ArrayList<>()).add(personName);
            }
        }

        final Map<LocalDate, List<Change>> changesByDate = new TreeMap<>();
        excludedByDate.forEach((date, names) -> changesByDate.computeIfAbsent(date, _ -> new ArrayList<>())
            .add(personsChange(closure, ChangeKind.EXCLUDED, names, locale)));
        includedByDate.forEach((date, names) -> changesByDate.computeIfAbsent(date, _ -> new ArrayList<>())
            .add(personsChange(closure, ChangeKind.INCLUDED, names, locale)));
        return changesByDate;
    }

    private static Change personsChange(CompanyClosureEntry closure, ChangeKind kind, List<String> names,
                                        Locale locale) {
        final Collator collator = Collator.getInstance(locale);
        return Change.ofPersons(closure.id(), closure.name(locale), kind, names.stream().sorted(collator).toList());
    }

    private static Changes toChanges(Map.Entry<LocalDate, List<Change>> changesOfDate, LocalDate today) {
        final LocalDate date = changesOfDate.getKey();
        return new Changes(date, !date.isAfter(today), changesOfDate.getValue());
    }

    private static boolean isWithin(LocalDate date, DateRange dateRange) {
        return dateRange.isOverlapping(new DateRange(date, date));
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
