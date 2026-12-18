package org.synyx.urlaubsverwaltung.extension.backup.backup;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonService;

import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.JULY;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CompanyClosureDataCollectionServiceTest {

    private static final Instant LAST_MODIFIED_AT = Instant.parse("2026-11-06T10:00:00Z");
    private static final MonthDay CHRISTMAS_EVE = MonthDay.of(DECEMBER, 24);

    @InjectMocks
    private CompanyClosureDataCollectionService sut;

    @Mock
    private CompanyClosureImportService companyClosureImportService;
    @Mock
    private CompanyClosureExceptionImportService companyClosureExceptionImportService;
    @Mock
    private PersonService personService;

    @Test
    void collectsAllVersions() {
        final CompanyClosureEntity christmasEve = closure(1L, 24, "companyclosure.name.christmasEve");
        final CompanyClosureEntity newYearsEve = closure(2L, 31, "companyclosure.name.newYearsEve");
        newYearsEve.setNameByLocale(Map.of(GERMAN, "Jahresabschluss"));
        when(companyClosureImportService.findAllClosures()).thenReturn(List.of(newYearsEve, christmasEve));
        final List<CompanyClosureVersionEntity> versions = List.of(
            changedVersion(1L, DayLength.FULL, LocalDate.of(2027, JANUARY, 1)),
            version(2L, DayLength.MORNING, null),
            version(1L, DayLength.NOON, null));
        versions.getFirst().setPeriod(new CompanyClosurePeriod(CHRISTMAS_EVE, MonthDay.of(DECEMBER, 26)));
        versions.get(1).setPeriod(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31)));
        when(companyClosureImportService.findAllVersions()).thenReturn(versions);

        when(personService.getAllPersonsByIds(List.of())).thenReturn(List.of());

        final List<CompanyClosureDTO> actual = sut.collectCompanyClosures();

        final List<CompanyClosureVersionDTO> christmasEveVersions = List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.NOON, CHRISTMAS_EVE, CHRISTMAS_EVE, null, null, null, null),
            new CompanyClosureVersionDTO(DayLengthDTO.FULL, CHRISTMAS_EVE, MonthDay.of(DECEMBER, 26), LocalDate.of(2027, JANUARY, 1), LAST_MODIFIED_AT, "office", null));
        final List<CompanyClosureVersionDTO> newYearsEveVersions = List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.MORNING, MonthDay.of(DECEMBER, 31), MonthDay.of(DECEMBER, 31), null, null, null, null));
        assertThat(actual).containsExactly(
            new CompanyClosureDTO(12, 24, "companyclosure.name.christmasEve", null, null, null, christmasEveVersions, 1L, List.of(), List.of()),
            new CompanyClosureDTO(12, 31, "companyclosure.name.newYearsEve", Map.of(GERMAN, "Jahresabschluss"), null, null, newYearsEveVersions, 2L, List.of(), List.of()));
    }

    @Test
    void collectsVacationTypeAndExceptions() {
        final CompanyClosureEntity christmasEve = closure(1L, 24, "companyclosure.name.christmasEve");
        when(companyClosureImportService.findAllClosures()).thenReturn(List.of(christmasEve));
        final CompanyClosureVersionEntity version = version(1L, DayLength.FULL, null);
        version.setVacationTypeId(5L);
        when(companyClosureImportService.findAllVersions()).thenReturn(List.of(version));
        final CompanyClosureExceptionEntity exception = new CompanyClosureExceptionEntity();
        exception.setCompanyClosureId(1L);
        exception.setPersonId(7L);
        exception.setOccurrenceYear(2026);
        exception.setApplicationId(10L);
        when(companyClosureExceptionImportService.findAll()).thenReturn(List.of(exception));
        final Person marlene = new Person("marlene", "Muster", "Marlene", "muster@example.org");
        marlene.setId(7L);
        when(personService.getAllPersonsByIds(List.of(new PersonId(7L)))).thenReturn(List.of(marlene));

        final List<CompanyClosureDTO> actual = sut.collectCompanyClosures();

        assertThat(actual).containsExactly(new CompanyClosureDTO(12, 24, "companyclosure.name.christmasEve", null, null, null,
            List.of(new CompanyClosureVersionDTO(DayLengthDTO.FULL, CHRISTMAS_EVE, CHRISTMAS_EVE, null, null, null, 5L)),
            1L, List.of(new CompanyClosureExceptionDTO("marlene", 2026, 10L)), List.of()));
    }

    @Test
    void collectsExcludedPersons() {
        final CompanyClosureEntity christmasEve = closure(1L, 24, "companyclosure.name.christmasEve");
        when(companyClosureImportService.findAllClosures()).thenReturn(List.of(christmasEve));
        when(companyClosureImportService.findAllVersions()).thenReturn(List.of(version(1L, DayLength.FULL, null)));
        final CompanyClosureExcludedPersonEntity excludedPerson = new CompanyClosureExcludedPersonEntity();
        excludedPerson.setId(3L);
        excludedPerson.setCompanyClosureId(1L);
        excludedPerson.setPersonId(7L);
        excludedPerson.setExcludedFrom(LocalDate.of(2026, JANUARY, 1));
        excludedPerson.setExcludedUntil(LocalDate.of(2026, JULY, 31));
        when(companyClosureImportService.findAllExcludedPersons()).thenReturn(List.of(excludedPerson));
        final Person marlene = new Person("marlene", "Muster", "Marlene", "muster@example.org");
        marlene.setId(7L);
        when(personService.getAllPersonsByIds(List.of(new PersonId(7L)))).thenReturn(List.of(marlene));

        final List<CompanyClosureDTO> actual = sut.collectCompanyClosures();

        assertThat(actual).extracting(CompanyClosureDTO::excludedPersons)
            .containsExactly(List.of(new CompanyClosureExcludedPersonDTO("marlene", LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, JULY, 31))));
    }

    private static CompanyClosureEntity closure(Long id, int dayOfMonth, String messageKey) {
        final CompanyClosureEntity entity = new CompanyClosureEntity();
        entity.setId(id);
        entity.setMonth(12);
        entity.setDayOfMonth(dayOfMonth);
        entity.setMessageKey(messageKey);
        return entity;
    }

    private static CompanyClosureVersionEntity changedVersion(Long closureId, DayLength dayLength, LocalDate validFrom) {
        final CompanyClosureVersionEntity entity = version(closureId, dayLength, validFrom);
        entity.setLastModifiedAt(LAST_MODIFIED_AT);
        entity.setLastModifiedBy(new Person("office", "Muster", "Marlene", "muster@example.org"));
        return entity;
    }

    private static CompanyClosureVersionEntity version(Long closureId, DayLength dayLength, LocalDate validFrom) {
        final CompanyClosureVersionEntity entity = new CompanyClosureVersionEntity();
        entity.setCompanyClosureId(closureId);
        entity.setPeriod(CompanyClosurePeriod.of(CHRISTMAS_EVE));
        entity.setDayLength(dayLength);
        entity.setValidFrom(validFrom);
        return entity;
    }
}
