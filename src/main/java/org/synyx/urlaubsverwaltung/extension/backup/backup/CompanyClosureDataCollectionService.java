package org.synyx.urlaubsverwaltung.extension.backup.backup;

import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntity;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureExcludedPersonEntity;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureImportService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersionEntity;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureExceptionEntity;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureExceptionImportService;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureExceptionDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureExcludedPersonDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureVersionDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.DayLengthDTO;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonService;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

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
        final List<CompanyClosureExcludedPersonEntity> excludedPersons = companyClosureImportService.findAllExcludedPersons();
        final List<PersonId> personIds = Stream.concat(exceptions.stream().map(CompanyClosureExceptionEntity::getPersonId), excludedPersons.stream().map(CompanyClosureExcludedPersonEntity::getPersonId))
            .distinct()
            .map(PersonId::new)
            .toList();
        final Map<Long, String> usernameByPersonId = personService.getAllPersonsByIds(personIds).stream()
            .collect(toMap(Person::getId, Person::getUsername));
        final ClosureChildren children = new ClosureChildren(versions, exceptions, excludedPersons, usernameByPersonId);
        return companyClosureImportService.findAllClosures().stream()
            .sorted(comparing(CompanyClosureEntity::getId))
            .map(closure -> toDto(closure, children))
            .toList();
    }

    private record ClosureChildren(List<CompanyClosureVersionEntity> versions, List<CompanyClosureExceptionEntity> exceptions,
                                   List<CompanyClosureExcludedPersonEntity> excludedPersons, Map<Long, String> usernameByPersonId) {
    }

    private static CompanyClosureDTO toDto(CompanyClosureEntity closure, ClosureChildren children) {
        final Map<Long, String> usernameByPersonId = children.usernameByPersonId();
        final List<CompanyClosureExceptionDTO> exceptionDtos = children.exceptions().stream()
            .filter(exception -> closure.getId().equals(exception.getCompanyClosureId()))
            .map(exception -> new CompanyClosureExceptionDTO(usernameByPersonId.get(exception.getPersonId()), exception.getOccurrenceYear(), exception.getApplicationId()))
            .toList();
        final List<CompanyClosureExcludedPersonDTO> excludedPersonDtos = children.excludedPersons().stream()
            .filter(excludedPerson -> closure.getId().equals(excludedPerson.getCompanyClosureId()))
            .sorted(comparing(CompanyClosureExcludedPersonEntity::getId))
            .map(excludedPerson -> toExcludedPersonDto(excludedPerson, usernameByPersonId))
            .toList();
        final List<CompanyClosureVersionDTO> versionDtos = versionsOf(closure, children.versions());
        final String externalIdOfLastModifier = optionalExternalUserId(closure.getLastModifiedBy());
        return new CompanyClosureDTO(closure.getMonth(), closure.getDayOfMonth(), closure.getMessageKey(), closure.getNameByLocale(),
            closure.getLastModifiedAt(), externalIdOfLastModifier, versionDtos, closure.getId(), exceptionDtos, excludedPersonDtos);
    }

    private static CompanyClosureExcludedPersonDTO toExcludedPersonDto(CompanyClosureExcludedPersonEntity excludedPerson, Map<Long, String> usernameByPersonId) {
        final String username = usernameByPersonId.get(excludedPerson.getPersonId());
        return new CompanyClosureExcludedPersonDTO(username, excludedPerson.getExcludedFrom(), excludedPerson.getExcludedUntil());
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
