package org.synyx.urlaubsverwaltung.extension.backup.model;

import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureExceptionEntity;

/**
 * @param personExternalId the external id of the person without applications for the occurrence
 * @param applicationId    id of the cancelled application in the backup
 */
public record CompanyClosureExceptionDTO(String personExternalId, int occurrenceYear, Long applicationId) {

    public CompanyClosureExceptionEntity toEntity(Long companyClosureId, Long personId, Long applicationId) {
        final CompanyClosureExceptionEntity entity = new CompanyClosureExceptionEntity();
        entity.setCompanyClosureId(companyClosureId);
        entity.setPersonId(personId);
        entity.setOccurrenceYear(occurrenceYear());
        entity.setApplicationId(applicationId);
        return entity;
    }
}
