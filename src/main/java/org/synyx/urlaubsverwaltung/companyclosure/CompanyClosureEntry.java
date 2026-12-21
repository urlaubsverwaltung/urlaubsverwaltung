package org.synyx.urlaubsverwaltung.companyclosure;

import org.jspecify.annotations.Nullable;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.PersonId;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import static java.util.Comparator.naturalOrder;
import static java.util.stream.Collectors.toSet;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

/**
 * A yearly recurring company closure with all its versions.
 *
 * @param id           identifies the closure, {@code null} for one that is not stored yet
 * @param nameByLocale resolves the name of the closure for a locale, e.g. "Heiligabend" for german
 * @param names        names given by a user per language, without the languages left empty; empty for a closure
 *                     provided by the application that has not been renamed
 * @param versions     sorted by {@code validFrom} ascending: the initial version without {@code validFrom} first,
 *                     the latest version last. {@link #versionAt(LocalDate)} relies on this order.
 * @param legacyDay    the day the closure was published to extensions with before closures covered a period, the start
 *                     of the period it was created with. {@code null} for one that is not stored yet.
 * @param exclusions   the persons the closure does not apply to, each for a range of days. A person may have several
 *                     exclusions that do not overlap, at most one of them without an end.
 */
public record CompanyClosureEntry(Long id, Function<Locale, String> nameByLocale, Map<Locale, String> names,
                                  List<CompanyClosureVersion> versions, @Nullable MonthDay legacyDay,
                                  List<CompanyClosureExclusion> exclusions) {

    /**
     * A closure that is not stored or not published, without a legacy day and without exclusions.
     */
    public CompanyClosureEntry(Long id, Function<Locale, String> nameByLocale, Map<Locale, String> names,
                               List<CompanyClosureVersion> versions) {
        this(id, nameByLocale, names, versions, null);
    }

    /**
     * A closure without exclusions.
     */
    public CompanyClosureEntry(Long id, Function<Locale, String> nameByLocale, Map<Locale, String> names,
                               List<CompanyClosureVersion> versions, @Nullable MonthDay legacyDay) {
        this(id, nameByLocale, names, versions, legacyDay, List.of());
    }

    /**
     * @param locale language of the reader
     * @return name of the closure in the given locale
     */
    public String name(Locale locale) {
        return nameByLocale.apply(locale);
    }

    /**
     * @return the days from which the versions after the initial one apply, ascending
     */
    public List<LocalDate> validFroms() {
        return versions.stream()
            .map(CompanyClosureVersion::validFrom)
            .filter(Objects::nonNull)
            .toList();
    }

    /**
     * @return the version valid at the given date, the last one starting at or before it
     */
    public Optional<CompanyClosureVersion> versionAt(LocalDate date) {
        CompanyClosureVersion valid = null;
        for (CompanyClosureVersion version : versions) {
            if (version.validFrom() == null || !version.validFrom().isAfter(date)) {
                valid = version;
            }
        }
        return Optional.ofNullable(valid);
    }

    /**
     * @return closed portion of the days of the version valid at the given date, {@link DayLength#ZERO} without one.
     * Unlike {@link #dayLengthOn(LocalDate)} regardless of whether the date is in its period.
     */
    public DayLength dayLengthAt(LocalDate date) {
        return versionAt(date).map(CompanyClosureVersion::dayLength).orElse(ZERO);
    }

    /**
     * @return the id of the absence type of the version valid at the given date, empty without one. Like
     * {@link #dayLengthAt(LocalDate)} regardless of whether the date is in its period.
     */
    public Optional<Long> vacationTypeIdAt(LocalDate date) {
        return versionAt(date).map(CompanyClosureVersion::vacationTypeId);
    }

    /**
     * The version valid at the date decides each day on its own, so a version from 1 January changes the days of a
     * period over the new year from 1 January on and keeps the days before.
     *
     * @return closed portion of the given date, {@link DayLength#ZERO} if it is not in the period of the version
     * valid at the date
     */
    public DayLength dayLengthOn(LocalDate date) {
        return versionAt(date)
            .filter(version -> version.period().contains(date))
            .map(CompanyClosureVersion::dayLength)
            .orElse(ZERO);
    }

    /**
     * @return the id of the absence type of the version valid at the given date, empty if the day is not in its period
     * or the version has no type
     */
    public Optional<Long> vacationTypeIdOn(LocalDate date) {
        if (dayLengthOn(date) == ZERO) {
            return Optional.empty();
        }
        return versionAt(date).map(CompanyClosureVersion::vacationTypeId);
    }

    /**
     * @return {@link DayLength#ZERO} for a typed day, its days are given as vacation instead of closed. Otherwise
     * {@link #dayLengthOn(LocalDate)}.
     */
    public DayLength closedDayLengthOn(LocalDate date) {
        return vacationTypeIdOn(date).isPresent() ? ZERO : dayLengthOn(date);
    }

    /**
     * @return the year in which the occurrence of the closure containing the date started: the year before for a date
     * in the new year part of a period over the new year, the year of the date otherwise
     */
    public int occurrenceYear(LocalDate date) {
        final CompanyClosurePeriod period = periodAt(date);
        final boolean inNewYearPart = period.crossesNewYear() && !date.isAfter(period.end().atYear(date.getYear()));
        return inNewYearPart ? date.getYear() - 1 : date.getYear();
    }

    /**
     * @return the period valid at the given date, the one of the first version before it starts
     */
    public CompanyClosurePeriod periodAt(LocalDate date) {
        return versionAt(date).orElseGet(versions::getFirst).period();
    }

    /**
     * @return whether the closure does not apply to the person at the given date
     */
    public boolean isExcluded(PersonId personId, LocalDate date) {
        return exclusions.stream().anyMatch(exclusion -> isExclusionOf(exclusion, personId, date));
    }

    private static boolean isExclusionOf(CompanyClosureExclusion exclusion, PersonId personId, LocalDate date) {
        return exclusion.personId().equals(personId) && exclusion.includes(date);
    }

    /**
     * @return the persons excluded now and from now on, the ones of exclusions without an end
     */
    public Set<PersonId> excludedPersonIds() {
        return exclusions.stream()
            .filter(CompanyClosureExclusion::isCurrent)
            .map(CompanyClosureExclusion::personId)
            .collect(toSet());
    }

    /**
     * Changes the excluded persons from the given date on, see {@link CompanyClosureExclusion#withSelection}.
     *
     * @param selectedPersonIds the persons to exclude from the date on
     * @param from              first day the selection applies to: the start of a new closure, today for a change
     * @return the closure with the changed exclusions
     */
    public CompanyClosureEntry withExcludedPersons(Set<PersonId> selectedPersonIds, LocalDate from) {
        final List<CompanyClosureExclusion> changed = CompanyClosureExclusion.withSelection(exclusions, selectedPersonIds, from);
        return new CompanyClosureEntry(id, nameByLocale, names, versions, legacyDay, changed);
    }

    /**
     * @param from first date to compare, earlier days are left as they are
     * @return whether both closures close a day at or after the given date
     */
    public boolean overlaps(CompanyClosureEntry other, LocalDate from) {
        // after the last "valid from" of both every year is the same, so one more year contains every closed day
        final LocalDate lastValidFrom = latestValidFrom(this, other, from);
        return new DateRange(from, lastValidFrom.plusYears(1)).stream()
            .anyMatch(date -> closesBoth(date, other));
    }

    private boolean closesBoth(LocalDate date, CompanyClosureEntry other) {
        return !dayLengthOn(date).isZero() && !other.dayLengthOn(date).isZero();
    }

    private static LocalDate latestValidFrom(CompanyClosureEntry entry, CompanyClosureEntry other, LocalDate from) {
        return Stream.concat(entry.validFroms().stream(), other.validFroms().stream())
            .filter(from::isBefore)
            .max(naturalOrder())
            .orElse(from);
    }
}
