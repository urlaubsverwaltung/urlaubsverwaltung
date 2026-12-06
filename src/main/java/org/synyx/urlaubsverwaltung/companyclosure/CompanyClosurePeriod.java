package org.synyx.urlaubsverwaltung.companyclosure;

import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.LocalDate;
import java.time.MonthDay;

import static java.time.Month.FEBRUARY;

/**
 * A yearly recurring period from {@code start} to {@code end}, both inclusive. It crosses the new year if the end
 * lies before the start, e.g. 24.12. to 06.01. A period over the end of February contains 29.02. in leap years.
 *
 * @param start first day of the period
 * @param end   last day of the period, the same as {@code start} for a single day
 */
public record CompanyClosurePeriod(MonthDay start, MonthDay end) {

    /**
     * a period must neither start nor end on it, since it does not exist every year
     */
    public static final MonthDay LEAP_DAY = MonthDay.of(FEBRUARY, 29);

    /**
     * @return the period of a single day
     */
    public static CompanyClosurePeriod of(MonthDay day) {
        return new CompanyClosurePeriod(day, day);
    }

    public boolean isSingleDay() {
        return start.equals(end);
    }

    /**
     * @return whether the period may close the given portion of its days: a period of several days closes whole days only
     */
    public boolean allows(DayLength dayLength) {
        return isSingleDay() || !dayLength.isHalfDay();
    }

    public boolean crossesNewYear() {
        return end.isBefore(start);
    }

    public boolean contains(MonthDay day) {
        if (crossesNewYear()) {
            return !day.isBefore(start) || !day.isAfter(end);
        }
        return !day.isBefore(start) && !day.isAfter(end);
    }

    public boolean contains(LocalDate date) {
        return contains(MonthDay.from(date));
    }
}
