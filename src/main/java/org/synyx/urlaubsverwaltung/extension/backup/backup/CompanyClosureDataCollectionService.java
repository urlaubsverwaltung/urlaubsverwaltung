package org.synyx.urlaubsverwaltung.extension.backup.backup;

import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntity;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureImportService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersionEntity;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureExceptionEntity;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureExceptionImportService;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureExceptionDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureVersionDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.DayLengthDTO;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonService;

import java.util.List;
import java.util.Map;

import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Comparator.nullsFirst;
import static java.util.stream.Collectors.toMap;
import static org.synyx.urlaubsverwaltung.extension.backup.backup.PersonHelper.optionalExternalUserId;

@Service
@ConditionalOnBackupCreateEnabled
class CompanyClosureDataCollectionService {

    private final CompanyClosureImportService companyClosureImportService;
    private final CompanyClosureExceptionImportService companyClosureExceptionImportService;
    private final PersonService personService;

    CompanyClosureDataCollectionService(CompanyClosureImportService companyClosureImportService,
                                        CompanyClosureExceptionImportService companyClosureExceptionImportService,
                                        PersonService personService) {
        this.companyClosureImportService = companyClosureImportService;
        this.companyClosureExceptionImportService = companyClosureExceptionImportService;
        this.personService = personService;
    }

    List<CompanyClosureDTO> collectCompanyClosures() {
        final List<CompanyClosureVersionEntity> versions = companyClosureImportService.findAllVersions();
        final List<CompanyClosureExceptionEntity> exceptions = companyClosureExceptionImportService.findAll();
        final Map<Long, String> usernameByPersonId = personService.getAllPersonsByIds(exceptions.stream().map(exception -> new PersonId(exception.getPersonId())).distinct().toList()).stream()
            .collect(toMap(Person::getId, Person::getUsername));
        return companyClosureImportService.findAllClosures().stream()
            .sorted(comparing(CompanyClosureEntity::getId))
            .map(closure -> toDto(closure, versions, exceptions, usernameByPersonId))
            .toList();
    }

    private static CompanyClosureDTO toDto(CompanyClosureEntity closure, List<CompanyClosureVersionEntity> versions,
                                           List<CompanyClosureExceptionEntity> exceptions, Map<Long, String> usernameByPersonId) {
        final List<CompanyClosureExceptionDTO> exceptionDtos = exceptions.stream()
            .filter(exception -> closure.getId().equals(exception.getCompanyClosureId()))
            .map(exception -> new CompanyClosureExceptionDTO(usernameByPersonId.get(exception.getPersonId()), exception.getOccurrenceYear(), exception.getApplicationId()))
            .toList();
        final List<CompanyClosureVersionDTO> versionDtos = versionsOf(closure, versions);
        final String externalIdOfLastModifier = optionalExternalUserId(closure.getLastModifiedBy());
        return new CompanyClosureDTO(closure.getMonth(), closure.getDayOfMonth(), closure.getMessageKey(), closure.getNameByLocale(),
            closure.getLastModifiedAt(), externalIdOfLastModifier, versionDtos, closure.getId(), exceptionDtos);
    }

    private static List<CompanyClosureVersionDTO> versionsOf(CompanyClosureEntity closure, List<CompanyClosureVersionEntity> versions) {
        return versions.stream()
            .filter(version -> closure.getId().equals(version.getCompanyClosureId()))
            .sorted(comparing(CompanyClosureVersionEntity::getValidFrom, nullsFirst(naturalOrder())))
            .map(CompanyClosureDataCollectionService::toVersionDto)
            .toList();
    }

    private static CompanyClosureVersionDTO toVersionDto(CompanyClosureVersionEntity version) {
        final DayLengthDTO dayLength = DayLengthDTO.valueOf(version.getDayLength().name());
        final String externalIdOfLastModifier = optionalExternalUserId(version.getLastModifiedBy());
        final CompanyClosurePeriod period = version.getPeriod();
        return new CompanyClosureVersionDTO(dayLength, period.start(), period.end(), version.getValidFrom(), version.getLastModifiedAt(), externalIdOfLastModifier, version.getVacationTypeId());
    }
}
