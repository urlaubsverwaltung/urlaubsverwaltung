package org.synyx.urlaubsverwaltung.extension.backup.backup;

import org.jspecify.annotations.Nullable;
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
import java.util.Objects;
import java.util.stream.Stream;

import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Comparator.nullsFirst;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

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
        final List<CompanyClosureEntity> closures = companyClosureImportService.findAllClosures();
        final List<PersonId> personIds = Stream.of(
                closures.stream().map(CompanyClosureEntity::getLastModifiedById),
                versions.stream().map(CompanyClosureVersionEntity::getLastModifiedById),
                exceptions.stream().map(CompanyClosureExceptionEntity::getPersonId))
            .flatMap(identity())
            .filter(Objects::nonNull)
            .distinct()
            .map(PersonId::new)
            .toList();
        final Map<Long, String> usernameByPersonId = personService.getAllPersonsByIds(personIds).stream()
            .collect(toMap(Person::getId, Person::getUsername));
        return closures.stream()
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
        final List<CompanyClosureVersionDTO> versionDtos = versionsOf(closure, versions, usernameByPersonId);
        final String externalIdOfLastModifier = usernameOf(closure.getLastModifiedById(), usernameByPersonId);
        return new CompanyClosureDTO(closure.getMonth(), closure.getDayOfMonth(), closure.getMessageKey(), closure.getNameByLocale(),
            closure.getLastModifiedAt(), externalIdOfLastModifier, versionDtos, closure.getId(), exceptionDtos);
    }

    private static List<CompanyClosureVersionDTO> versionsOf(CompanyClosureEntity closure, List<CompanyClosureVersionEntity> versions,
                                                             Map<Long, String> usernameByPersonId) {
        return versions.stream()
            .filter(version -> closure.getId().equals(version.getCompanyClosureId()))
            .sorted(comparing(CompanyClosureVersionEntity::getValidFrom, nullsFirst(naturalOrder())))
            .map(version -> toVersionDto(version, usernameByPersonId))
            .toList();
    }

    private static CompanyClosureVersionDTO toVersionDto(CompanyClosureVersionEntity version, Map<Long, String> usernameByPersonId) {
        final DayLengthDTO dayLength = DayLengthDTO.valueOf(version.getDayLength().name());
        final String externalIdOfLastModifier = usernameOf(version.getLastModifiedById(), usernameByPersonId);
        final CompanyClosurePeriod period = version.getPeriod();
        return new CompanyClosureVersionDTO(dayLength, period.start(), period.end(), version.getValidFrom(), version.getLastModifiedAt(), externalIdOfLastModifier, version.getVacationTypeId());
    }

    /**
     * @return the username of the person, {@code null} if there is none or the person is deleted
     */
    private static @Nullable String usernameOf(@Nullable Long personId, Map<Long, String> usernameByPersonId) {
        return personId == null ? null : usernameByPersonId.get(personId);
    }
}
