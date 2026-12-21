package org.synyx.urlaubsverwaltung.extension.backup.model;

import jakarta.annotation.Nullable;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureExcludedPersonEntity;

import java.time.LocalDate;

/**
 * @param personExternalId the external id of the person the closure does not apply to
 * @param from             first day of the exclusion
 * @param until            last day of the exclusion, {@code null} while the person is excluded
 */
public record CompanyClosureExcludedPersonDTO(String personExternalId, LocalDate from, @Nullable LocalDate until) {

    public CompanyClosureExcludedPersonEntity toEntity(Long companyClosureId, Long personId) {
        final CompanyClosureExcludedPersonEntity entity = new CompanyClosureExcludedPersonEntity();
        entity.setCompanyClosureId(companyClosureId);
        entity.setPersonId(personId);
        entity.setExcludedFrom(from());
        entity.setExcludedUntil(until());
        return entity;
    }
}
