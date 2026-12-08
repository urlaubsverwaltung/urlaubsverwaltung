package org.synyx.urlaubsverwaltung.extension.backup.restore;

import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.application.application.ApplicationEntity;
import org.synyx.urlaubsverwaltung.application.application.ApplicationImportService;
import org.synyx.urlaubsverwaltung.application.application.HolidayReplacementEntity;
import org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentImportService;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeEntity;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeImportService;
import org.synyx.urlaubsverwaltung.extension.backup.model.ApplicationBackupDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.ApplicationCommentDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.ApplicationDTO;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.util.stream.Collectors.toMap;

@Service
@ConditionalOnBackupRestoreEnabled
class ApplicationRestoreService {

    private final ApplicationCommentImportService applicationCommentImportService;
    private final ApplicationImportService applicationImportService;
    private final VacationTypeImportService vacationTypeImportService;
    private final PersonService personService;

    ApplicationRestoreService(ApplicationCommentImportService applicationCommentImportService,
                              ApplicationImportService applicationImportService,
                              VacationTypeImportService vacationTypeImportService,
                              PersonService personService
    ) {
        this.applicationCommentImportService = applicationCommentImportService;
        this.applicationImportService = applicationImportService;
        this.vacationTypeImportService = vacationTypeImportService;
        this.personService = personService;
    }

    /**
     * Restores the vacation types first, closures and applications refer to them.
     */
    List<VacationTypeTuple> restoreVacationTypes(ApplicationBackupDTO applications) {
        return importVacationTypes(applications);
    }

    static Map<Long, Long> newVacationTypeIdByOldId(List<VacationTypeTuple> createdVacationTypes) {
        return createdVacationTypes.stream()
            .collect(toMap(VacationTypeTuple::idOfImport, tuple -> tuple.createdVacationType().getId()));
    }

    /**
     * @param newCompanyClosureIdByOldId the restored closures by their id in the backup
     */
    RestoredApplications restoreApplications(ApplicationBackupDTO applications, List<VacationTypeTuple> createdVacationTypes, Map<Long, Long> newCompanyClosureIdByOldId) {
        return new RestoredApplications(importApplications(applications, createdVacationTypes, newCompanyClosureIdByOldId), newVacationTypeIdByOldId(createdVacationTypes));
    }

    /**
     * @param createdVacationTypes list of already imported vacationTypes also including the id of the vacation type id in the backup
     * @param originVacationTypeId the id of the vacation type in the backup
     * @return
     */
    private static Optional<VacationTypeTuple> resolveCreatedVacationTypeByOriginId(List<VacationTypeTuple> createdVacationTypes, Long originVacationTypeId) {
        return createdVacationTypes.stream().filter(tuple -> tuple.idOfImport.equals(originVacationTypeId)).findFirst();
    }

    private List<ImportedIdTuple> importApplications(ApplicationBackupDTO applications, List<VacationTypeTuple> createdVacationTypes, Map<Long, Long> newCompanyClosureIdByOldId) {
        return applications.applications().stream().map(applicationDTO -> resolveCreatedVacationTypeByOriginId(createdVacationTypes, applicationDTO.vacationTypeId()).map(vacationTypeTuple -> {
                final ApplicationEntity createdApplicationEntity = importApplication(applicationDTO, vacationTypeTuple.createdVacationType, newCompanyClosureIdByOldId);
                importApplicationComments(applicationDTO.applicationComments(), createdApplicationEntity);
                return new ImportedIdTuple(applicationDTO.id(), createdApplicationEntity.getId());
            }).orElseThrow(() ->
                // somehow we could not import given application to vacation type with origin Id = applicationDTO.vacationTypeId()
                new IllegalStateException("Could not find vacation type with id " + applicationDTO.vacationTypeId()))
        ).toList();
    }

    private List<VacationTypeTuple> importVacationTypes(ApplicationBackupDTO applications) {
        return applications.vacationTypes().stream()
            .map(vacationType -> {
                final VacationTypeEntity createdVacationType = vacationTypeImportService.importVacationType(vacationType.toVacationType());
                return new VacationTypeTuple(vacationType.id(), createdVacationType);
            })
            .toList();
    }

    private void importApplicationComments(List<ApplicationCommentDTO> applicationComments, ApplicationEntity createdApplicationEntity) {
        applicationComments.forEach(comment -> {
            // it can happen that the comment autor was deleted in the past
            // and so there will no person be found for the given externalId
            final Person author = findOptionalPerson(comment.externalId());
            applicationCommentImportService.importApplicationComment(comment.toApplicationCommentEntity(author, createdApplicationEntity.getId()));
        });
    }

    private ApplicationEntity importApplication(ApplicationDTO applicationDTO, VacationTypeEntity createdVacationType, Map<Long, Long> newCompanyClosureIdByOldId) {
        final List<HolidayReplacementEntity> holidayReplacements = applicationDTO.holidayReplacements().stream()
            .map(replacementDTO -> {
                final Person person = getPerson(replacementDTO.externalId());
                return replacementDTO.toHolidayReplacementEntity(person);
            })
            .toList();

        final Person person = getPerson(applicationDTO.personExternalId());
        // following persons can be null because
        // in the past they were possibly deleted
        final Person applier = findOptionalPerson(applicationDTO.applierExternalId());
        final Person boss = findOptionalPerson(applicationDTO.bossExternalId());
        final Person canceller = findOptionalPerson(applicationDTO.cancellerExternalId());

        final Long companyClosureId = Optional.ofNullable(applicationDTO.companyClosureId()).map(newCompanyClosureIdByOldId::get).orElse(null);
        final ApplicationEntity applicationEntity = applicationDTO.toApplicationEntity(createdVacationType, person, applier, boss, canceller, holidayReplacements, companyClosureId);

        return applicationImportService.importApplication(applicationEntity);
    }

    /**
     * Get a person by external id aka username, when a person is not found a runtime exception is thrown.
     *
     * @param externalId external id / username
     * @return
     */
    private Person getPerson(String externalId) {
        return personService.getPersonByUsername(externalId).orElseThrow();
    }

    private Person findOptionalPerson(String externalId) {
        return Optional.ofNullable(externalId)
            .flatMap(personService::getPersonByUsername)
            .orElse(null);
    }

    record VacationTypeTuple(Long idOfImport, VacationTypeEntity createdVacationType) {
    }

    record RestoredApplications(List<ImportedIdTuple> createdApplications, Map<Long, Long> newVacationTypeIdByOldId) {
    }
}
