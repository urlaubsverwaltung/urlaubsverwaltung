package org.synyx.urlaubsverwaltung.extension.backup.model;

import jakarta.annotation.Nullable;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersionEntity;
import org.synyx.urlaubsverwaltung.person.Person;

import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;

/**
 * @param dayLength                the closed portion of each day of the period
 * @param start                    first day of the period, {@code null} in a backup written before closures covered a
 *                                 period
 * @param end                      last day of the period, {@code null} like {@code start}
 * @param externalIdOfLastModifier the external id of the person who changed the version last
 */
public record CompanyClosureVersionDTO(DayLengthDTO dayLength, @Nullable MonthDay start, @Nullable MonthDay end,
                                       @Nullable LocalDate validFrom, @Nullable Instant lastModifiedAt,
                                       @Nullable String externalIdOfLastModifier) {

    /**
     * @param dayOfClosure the day of the closure, the period of a version without one, {@code null} if the backup
     *                     has the period of each version
     */
    public CompanyClosureVersionEntity toEntity(@Nullable Person lastModifier, @Nullable MonthDay dayOfClosure) {
        final CompanyClosureVersionEntity entity = new CompanyClosureVersionEntity();
        final CompanyClosurePeriod period = start() == null || end() == null
            ? CompanyClosurePeriod.of(dayOfClosure)
            : new CompanyClosurePeriod(start(), end());
        entity.setPeriod(period);
        entity.setDayLength(dayLength().toDayLength());
        entity.setValidFrom(validFrom());
        entity.setLastModifiedAt(lastModifiedAt());
        entity.setLastModifiedBy(lastModifier);
        return entity;
    }
}
