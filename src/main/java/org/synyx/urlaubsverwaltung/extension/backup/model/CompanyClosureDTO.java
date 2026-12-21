package org.synyx.urlaubsverwaltung.extension.backup.model;

import jakarta.annotation.Nullable;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntity;
import org.synyx.urlaubsverwaltung.person.Person;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * @param month                    month of the day of the closure, written for closures created before they
 *                                 covered a period, read for the versions of a backup without their period
 * @param dayOfMonth               day of month of the day of the closure, see {@code month}
 * @param externalIdOfLastModifier the external id of the person who changed the closure last
 * @param id                       id of the closure in the backup, {@code null} in a backup written before applications
 *                                 referred to closures
 * @param exceptions               {@code null} in a backup written before closures had exceptions
 * @param excludedPersons          {@code null} in a backup written before persons could be excluded from closures
 */
public record CompanyClosureDTO(@Nullable Integer month, @Nullable Integer dayOfMonth, String messageKey, Map<Locale, String> names, @Nullable Instant lastModifiedAt,
                                @Nullable String externalIdOfLastModifier, List<CompanyClosureVersionDTO> versions,
                                @Nullable Long id, @Nullable List<CompanyClosureExceptionDTO> exceptions,
                                @Nullable List<CompanyClosureExcludedPersonDTO> excludedPersons) {

    public CompanyClosureEntity toEntity(@Nullable Person lastModifier) {
        final CompanyClosureEntity entity = new CompanyClosureEntity();
        entity.setMonth(month());
        entity.setDayOfMonth(dayOfMonth());
        entity.setMessageKey(messageKey());
        entity.setNameByLocale(names());
        entity.setLastModifiedAt(lastModifiedAt());
        entity.setLastModifiedBy(lastModifier);
        return entity;
    }
}
