package org.synyx.urlaubsverwaltung.extension.backup.restore;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntity;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureExcludedPersonEntity;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureImportService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersionEntity;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureExceptionImportService;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureExceptionDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureExcludedPersonDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureVersionDTO;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;

import java.time.MonthDay;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;

@Service
@ConditionalOnBackupRestoreEnabled
class CompanyClosureRestoreService {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final CompanyClosureImportService companyClosureImportService;
    private final CompanyClosureExceptionImportService companyClosureExceptionImportService;
    private final PersonService personService;

    CompanyClosureRestoreService(CompanyClosureImportService companyClosureImportService,
                                 CompanyClosureExceptionImportService companyClosureExceptionImportService,
                                 PersonService personService) {
        this.companyClosureImportService = companyClosureImportService;
        this.companyClosureExceptionImportService = companyClosureExceptionImportService;
        this.personService = personService;
    }

    /**
     * @param newVacationTypeIdByOldId the restored vacation types by their id in the backup
     * @return the restored closures' ids by their id in the backup, closures of a backup without ids are left out
     */
    Map<Long, Long> restore(List<CompanyClosureDTO> companyClosures, Map<Long, Long> newVacationTypeIdByOldId) {

        // default closures may already exist (created on initial settings), the restore must leave exactly the backup's closures
        companyClosureImportService.deleteAll();

        final Map<Long, Long> newClosureIdByOldId = new HashMap<>();
        for (CompanyClosureDTO dto : companyClosures) {
            final CompanyClosureEntity closure = dto.toEntity(findLastModifier(dto.externalIdOfLastModifier()));
            final List<CompanyClosureVersionEntity> versions = dto.versions().stream()
                .map(version -> toEntity(version, closure.getLegacyDay(),
                    Optional.ofNullable(version.vacationTypeId()).map(newVacationTypeIdByOldId::get).orElse(null)))
                .toList();
            final CompanyClosureEntity saved = companyClosureImportService.importCompanyClosure(closure, versions);
            companyClosureImportService.importExcludedPersons(excludedPersonsOf(dto, saved.getId()));
            if (dto.id() != null) {
                newClosureIdByOldId.put(dto.id(), saved.getId());
            }
        }

        LOG.info("Restored {} companyClosures.", companyClosures.size());
        return newClosureIdByOldId;
    }

    /**
     * Restores the exceptions after the applications they were made with.
     *
     * @param newApplicationIdByOldId the restored applications by their id in the backup
     */
    void restoreExceptions(List<CompanyClosureDTO> companyClosures, Map<Long, Long> newClosureIdByOldId, Map<Long, Long> newApplicationIdByOldId) {
        for (CompanyClosureDTO dto : companyClosures) {
            if (dto.id() == null || dto.exceptions() == null) {
                continue;
            }
            for (CompanyClosureExceptionDTO exception : dto.exceptions()) {
                final Optional<Person> person = Optional.ofNullable(exception.personExternalId()).flatMap(personService::getPersonByUsername);
                final Long applicationId = newApplicationIdByOldId.get(exception.applicationId());
                if (person.isEmpty() || applicationId == null) {
                    LOG.warn("Skip company closure exception of person={} and application with old id={}, one of them is not restored", exception.personExternalId(), exception.applicationId());
                    continue;
                }
                companyClosureExceptionImportService.importException(exception.toEntity(newClosureIdByOldId.get(dto.id()), person.get().getId(), applicationId));
            }
        }
    }

    /**
     * @return the excluded persons of the closure, without the ones whose person is not restored
     */
    private List<CompanyClosureExcludedPersonEntity> excludedPersonsOf(CompanyClosureDTO dto, Long closureId) {
        if (dto.excludedPersons() == null) {
            return List.of();
        }
        final List<CompanyClosureExcludedPersonEntity> excludedPersons = new ArrayList<>();
        for (CompanyClosureExcludedPersonDTO excludedPerson : dto.excludedPersons()) {
            final Optional<Person> person = Optional.ofNullable(excludedPerson.personExternalId()).flatMap(personService::getPersonByUsername);
            if (person.isPresent()) {
                excludedPersons.add(excludedPerson.toEntity(closureId, person.get().getId()));
            } else {
                LOG.warn("Skip company closure exclusion of person={}, the person is not restored", excludedPerson.personExternalId());
            }
        }
        return excludedPersons;
    }

    private CompanyClosureVersionEntity toEntity(CompanyClosureVersionDTO dto, @Nullable MonthDay legacyDay, @Nullable Long vacationTypeId) {
        return dto.toEntity(findLastModifier(dto.externalIdOfLastModifier()), legacyDay, vacationTypeId);
    }

    /**
     * The person may be deleted or missing in the backup, the closure is restored without its last modifier then.
     */
    private Person findLastModifier(String externalId) {
        return Optional.ofNullable(externalId)
            .flatMap(personService::getPersonByUsername)
            .orElse(null);
    }
}
