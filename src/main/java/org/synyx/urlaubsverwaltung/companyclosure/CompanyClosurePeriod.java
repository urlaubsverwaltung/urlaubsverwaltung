package org.synyx.urlaubsverwaltung.companyclosure;

import java.time.LocalDate;
import java.time.MonthDay;

/**
 * A yearly recurring period from {@code start} to {@code end}, both inclusive. It crosses the new year if the end
 * lies before the start, e.g. 24.12. to 06.01. A period over the end of February contains 29.02. in leap years.
 *
 * @param start first day of the period
 * @param end   last day of the period, the same as {@code start} for a single day
 */
public record CompanyClosurePeriod(MonthDay start, MonthDay end) {

    /**
     * @return the period of a single day
     */
    public static CompanyClosurePeriod of(MonthDay day) {
        return new CompanyClosurePeriod(day, day);
    }

    public boolean isSingleDay() {
        return start.equals(end);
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

    /**
     * @return whether both periods share at least one day
     */
    public boolean overlaps(CompanyClosurePeriod other) {
        return contains(other.start) || other.contains(start);
    }
}
