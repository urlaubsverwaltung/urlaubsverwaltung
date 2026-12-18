package org.synyx.urlaubsverwaltung.companyclosure;

import org.jspecify.annotations.Nullable;
import org.synyx.urlaubsverwaltung.person.PersonId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static java.util.Comparator.comparing;

/**
 * A person the closure does not apply to: the days of the closure are work days for the person, a closure with an
 * absence type gives the person no applications.
 *
 * @param personId identifies the excluded person
 * @param from     first day of the exclusion: the start of a closure created with the person excluded, the day of the
 *                 change otherwise, so a change does not affect the past
 * @param until    last day of the exclusion, the day before the person was included again, {@code null} while the
 *                 person is excluded
 */
public record CompanyClosureExclusion(PersonId personId, LocalDate from, @Nullable LocalDate until) {

    /**
     * @return whether the person is excluded at the given date
     */
    public boolean includes(LocalDate date) {
        return !date.isBefore(from) && (until == null || !date.isAfter(until));
    }

    /**
     * @return whether the person is still excluded, i.e. the exclusion has no end
     */
    public boolean isCurrent() {
        return until == null;
    }

    /**
     * Changes the excluded persons from the given date on and keeps the days before it as they are: a person no longer
     * selected is excluded until the day before, a person selected anew from the date on. An exclusion that would
     * start at or after the date is dropped instead of ended.
     *
     * @param exclusions        the exclusions so far
     * @param selectedPersonIds the persons to exclude from the date on
     * @param from              first day the selection applies to: the start of a new closure, today for a change
     * @return the changed exclusions, the ones so far in their order followed by the new ones. Equal to the given ones
     * if the selection changes nothing.
     */
    public static List<CompanyClosureExclusion> withSelection(List<CompanyClosureExclusion> exclusions,
                                                              Set<PersonId> selectedPersonIds, LocalDate from) {
        final List<CompanyClosureExclusion> changed = new ArrayList<>();
        final List<PersonId> alreadyExcluded = new ArrayList<>();
        for (CompanyClosureExclusion exclusion : exclusions) {
            if (!exclusion.isCurrent()) {
                changed.add(exclusion);
            } else if (selectedPersonIds.contains(exclusion.personId())) {
                changed.add(exclusion);
                alreadyExcluded.add(exclusion.personId());
            } else if (exclusion.from().isBefore(from)) {
                changed.add(new CompanyClosureExclusion(exclusion.personId(), exclusion.from(), from.minusDays(1)));
            }
        }
        selectedPersonIds.stream()
            .filter(personId -> !alreadyExcluded.contains(personId))
            .sorted(comparing(PersonId::value))
            .map(personId -> new CompanyClosureExclusion(personId, from, null))
            .forEach(changed::add);
        return List.copyOf(changed);
    }
}
