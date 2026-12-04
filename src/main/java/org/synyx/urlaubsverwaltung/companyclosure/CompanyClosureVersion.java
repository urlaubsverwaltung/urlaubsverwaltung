package org.synyx.urlaubsverwaltung.companyclosure;

import jakarta.annotation.Nullable;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.LocalDate;

/**
 * @param period    the yearly recurring days of the closure
 * @param dayLength closed portion of each day of the period, {@link DayLength#ZERO} if there is no closure. A half day
 *                  for a single day period only.
 * @param validFrom first date this version applies to, {@code null} for all years before the next version
 * @param vacationTypeId id of the absence type the days are given as vacation with, {@code null} if the days are
 *                      closed days. A plain id, this package does not know vacation types.
 */
public record CompanyClosureVersion(CompanyClosurePeriod period, DayLength dayLength, @Nullable LocalDate validFrom,
                                    @Nullable Long vacationTypeId) {

    public CompanyClosureVersion(CompanyClosurePeriod period, DayLength dayLength, @Nullable LocalDate validFrom) {
        this(period, dayLength, validFrom, null);
    }
}
