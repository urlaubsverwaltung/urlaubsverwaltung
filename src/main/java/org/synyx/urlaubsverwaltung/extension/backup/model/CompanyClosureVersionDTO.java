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
 * @param vacationTypeId           id of the vacation type in the backup, {@code null} in a backup written before closures
 *                                 had a vacation type
 */
public record CompanyClosureVersionDTO(DayLengthDTO dayLength, @Nullable MonthDay start, @Nullable MonthDay end,
                                       @Nullable LocalDate validFrom, @Nullable Instant lastModifiedAt,
                                       @Nullable String externalIdOfLastModifier, @Nullable Long vacationTypeId) {

    /**
     * @param dayOfClosure the day of the closure, the period of a version without one, {@code null} if the backup
     *                     has the period of each version
     * @param restoredVacationTypeId the id of the restored vacation type, {@code null} if the version has none
     */
    public CompanyClosureVersionEntity toEntity(@Nullable Person lastModifier, @Nullable MonthDay dayOfClosure, @Nullable Long restoredVacationTypeId) {
        final CompanyClosureVersionEntity entity = new CompanyClosureVersionEntity();
        final CompanyClosurePeriod period = start() == null || end() == null
            ? CompanyClosurePeriod.of(dayOfClosure)
            : new CompanyClosurePeriod(start(), end());
        entity.setPeriod(period);
        entity.setDayLength(dayLength().toDayLength());
        entity.setValidFrom(validFrom());
        entity.setVacationTypeId(restoredVacationTypeId);
        entity.setLastModifiedAt(lastModifiedAt());
        entity.setLastModifiedBy(lastModifier);
        return entity;
    }
}
