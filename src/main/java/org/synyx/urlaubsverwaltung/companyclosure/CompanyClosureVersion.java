package org.synyx.urlaubsverwaltung.companyclosure;

import jakarta.annotation.Nullable;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.LocalDate;

/**
 * @param period    the yearly recurring days of the closure
 * @param dayLength closed portion of each day of the period, {@link DayLength#ZERO} if there is no closure. A half day
 *                  for a single day period only.
 * @param validFrom first date this version applies to, {@code null} for all years before the next version
 */
public record CompanyClosureVersion(CompanyClosurePeriod period, DayLength dayLength, @Nullable LocalDate validFrom) {
}
