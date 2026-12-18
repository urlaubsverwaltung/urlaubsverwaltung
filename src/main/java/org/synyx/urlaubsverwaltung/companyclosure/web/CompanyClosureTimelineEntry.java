package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.jspecify.annotations.Nullable;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeColor;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;

/**
 * An entry of the timeline of company closures: days of a closure, changes of closures or of their excluded persons,
 * today or, in the form of a closure, a version that can be changed. The template tells them apart by {@link #kind()}.
 */
sealed interface CompanyClosureTimelineEntry {

    /**
     * @return the day the entry is placed at: the first day of a closure, the "valid from" of a change or today
     */
    LocalDate date();

    /**
     * @return {@code occurrence}, {@code changes}, {@code today} or {@code version}
     */
    String kind();

    /**
     * The consecutive days of one closure that one version closes, e.g. 27 to 30 December 2026.
     *
     * @param dayLength         closed portion of each day, a half day for a single day only
     * @param vacationTypeLabel label of the absence type the days are given as vacation with, {@code null} for days
     *                          closed without deduction
     * @param vacationTypeColor color of that absence type, {@code null} without one
     * @param past              whether the last day is before today
     * @param ongoing           whether today is one of the days
     */
    record Occurrence(LocalDate start, LocalDate end, Long closureId, String name, DayLength dayLength,
                      @Nullable String vacationTypeLabel, @Nullable VacationTypeColor vacationTypeColor,
                      boolean past, boolean ongoing) implements CompanyClosureTimelineEntry {

        @Override
        public LocalDate date() {
            return start;
        }

        @Override
        public String kind() {
            return "occurrence";
        }

        /**
         * @return the days as period without year, to show them like the periods of the versions
         */
        public CompanyClosurePeriod period() {
            return new CompanyClosurePeriod(MonthDay.from(start), MonthDay.from(end));
        }
    }

    /**
     * The changes of all closures that take effect on the same day.
     *
     * @param past whether they have taken effect by today
     */
    record Changes(LocalDate date, boolean past, List<Change> changes) implements CompanyClosureTimelineEntry {

        @Override
        public String kind() {
            return "changes";
        }
    }

    /**
     * Today, between the past and the coming entries.
     */
    record Today(LocalDate date) implements CompanyClosureTimelineEntry {

        @Override
        public String kind() {
            return "today";
        }
    }

    /**
     * A version in the form of a closure, placed where it takes effect, whose fields the template renders.
     */
    record Version(LocalDate date) implements CompanyClosureTimelineEntry {

        @Override
        public String kind() {
            return "version";
        }
    }

    /**
     * The change of one closure by one of its versions.
     *
     * @param kind                      what the version does to the closure
     * @param period                    the period of the version
     * @param previousPeriod            the period before, {@code null} if it is unchanged or there is none
     * @param dayLength                 the day length of the version
     * @param previousDayLength         the day length before, {@code null} if it is unchanged or there is none
     * @param typeChanged               whether the version changes the absence type, the labels are {@code null}
     *                                  for days closed without deduction
     * @param vacationTypeLabel         label of the absence type of the version
     * @param previousVacationTypeLabel label of the absence type before
     * @param personNames               the names of the persons excluded or included again, sorted, empty for a
     *                                  change of a version
     */
    record Change(Long closureId, String name, ChangeKind kind, @Nullable CompanyClosurePeriod period,
                  @Nullable CompanyClosurePeriod previousPeriod, @Nullable DayLength dayLength,
                  @Nullable DayLength previousDayLength, boolean typeChanged, @Nullable String vacationTypeLabel,
                  @Nullable String previousVacationTypeLabel, List<String> personNames) {

        /**
         * The change of one closure by one of its versions.
         */
        Change(Long closureId, String name, ChangeKind kind, CompanyClosurePeriod period,
               @Nullable CompanyClosurePeriod previousPeriod, DayLength dayLength,
               @Nullable DayLength previousDayLength, boolean typeChanged, @Nullable String vacationTypeLabel,
               @Nullable String previousVacationTypeLabel) {
            this(closureId, name, kind, period, previousPeriod, dayLength, previousDayLength, typeChanged,
                vacationTypeLabel, previousVacationTypeLabel, List.of());
        }

        /**
         * The persons a closure no longer or again applies to from a day on.
         *
         * @param kind {@link ChangeKind#EXCLUDED} or {@link ChangeKind#INCLUDED}
         */
        static Change ofPersons(Long closureId, String name, ChangeKind kind, List<String> personNames) {
            return new Change(closureId, name, kind, null, null, null, null, false, null, null, personNames);
        }
    }

    enum ChangeKind {
        /**
         * the first version of a closure created from a date on
         */
        NEW,
        /**
         * a version without closed days
         */
        DROPPED,
        /**
         * a version changing period, day length or absence type
         */
        CHANGED,
        /**
         * persons the closure no longer applies to from the day on
         */
        EXCLUDED,
        /**
         * persons the closure applies to again from the day on, their exclusion ended the day before
         */
        INCLUDED
    }
}
