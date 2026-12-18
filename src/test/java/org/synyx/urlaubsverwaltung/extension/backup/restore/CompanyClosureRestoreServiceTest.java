package org.synyx.urlaubsverwaltung.extension.backup.restore;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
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
import org.synyx.urlaubsverwaltung.person.PersonService;

import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CompanyClosureRestoreServiceTest {

    private static final MonthDay CHRISTMAS_EVE = MonthDay.of(DECEMBER, 24);

    private CompanyClosureRestoreService sut;

    @Mock
    private CompanyClosureImportService companyClosureImportService;
    @Mock
    private CompanyClosureExceptionImportService companyClosureExceptionImportService;
    @Mock
    private PersonService personService;

    @Captor
    private ArgumentCaptor<CompanyClosureEntity> closureCaptor;
    @Captor
    private ArgumentCaptor<List<CompanyClosureVersionEntity>> versionsCaptor;

    @BeforeEach
    void setUp() {
        sut = new CompanyClosureRestoreService(companyClosureImportService, companyClosureExceptionImportService, personService);
    }

    @Test
    void restoresCompanyClosures() {
        importAssignsIds();
        final List<CompanyClosureVersionDTO> christmasEveVersions = List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.NOON, CHRISTMAS_EVE, CHRISTMAS_EVE, null, null, null, null),
            new CompanyClosureVersionDTO(DayLengthDTO.FULL, CHRISTMAS_EVE, MonthDay.of(DECEMBER, 26), LocalDate.of(2027, JANUARY, 1), null, null, null));
        final List<CompanyClosureVersionDTO> newYearsEveVersions = List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.MORNING, MonthDay.of(DECEMBER, 31), MonthDay.of(DECEMBER, 31), null, null, null, null));
        final CompanyClosureDTO christmasEve = new CompanyClosureDTO(12, 24, "companyclosure.name.christmasEve", null, null, null, christmasEveVersions, null, null, null);
        final CompanyClosureDTO newYearsEve = new CompanyClosureDTO(12, 31, "companyclosure.name.newYearsEve", Map.of(GERMAN, "Jahresabschluss"), null, null, newYearsEveVersions, null, null, null);

        sut.restore(List.of(christmasEve, newYearsEve), Map.of());

        final InOrder inOrder = inOrder(companyClosureImportService);
        inOrder.verify(companyClosureImportService).deleteAll();
        inOrder.verify(companyClosureImportService, times(2)).importCompanyClosure(closureCaptor.capture(), versionsCaptor.capture());

        assertThat(closureCaptor.getAllValues()).extracting(CompanyClosureEntity::getMessageKey).containsExactly("companyclosure.name.christmasEve", "companyclosure.name.newYearsEve");
        assertThat(closureCaptor.getAllValues()).extracting(CompanyClosureEntity::getNameByLocale).containsExactly(null, Map.of(GERMAN, "Jahresabschluss"));
        assertThat(closureCaptor.getAllValues()).extracting(CompanyClosureEntity::getDayOfMonth).containsExactly(24, 31);
        assertThat(closureCaptor.getAllValues()).extracting(CompanyClosureEntity::getMonth).containsExactly(12, 12);
        assertThat(versionsCaptor.getAllValues().get(0))
            .extracting(CompanyClosureVersionEntity::getPeriod, CompanyClosureVersionEntity::getDayLength, CompanyClosureVersionEntity::getValidFrom)
            .containsExactly(
                tuple(CompanyClosurePeriod.of(CHRISTMAS_EVE), DayLength.NOON, null),
                tuple(new CompanyClosurePeriod(CHRISTMAS_EVE, MonthDay.of(DECEMBER, 26)), DayLength.FULL, LocalDate.of(2027, JANUARY, 1)));
        assertThat(versionsCaptor.getAllValues().get(1))
            .extracting(CompanyClosureVersionEntity::getDayLength)
            .containsExactly(DayLength.MORNING);
    }

    @Test
    void restoresBackupWithoutPeriodWithDayOfClosure() {
        importAssignsIds();
        final CompanyClosureDTO christmasEve = new CompanyClosureDTO(12, 24, "companyclosure.name.christmasEve", null, null, null, List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.NOON, null, null, null, null, null, null)), null, null, null);

        sut.restore(List.of(christmasEve), Map.of());

        verify(companyClosureImportService).importCompanyClosure(closureCaptor.capture(), versionsCaptor.capture());
        assertThat(versionsCaptor.getValue())
            .extracting(CompanyClosureVersionEntity::getPeriod)
            .containsExactly(CompanyClosurePeriod.of(CHRISTMAS_EVE));
    }

    @Test
    void restoresLastModifier() {
        importAssignsIds();
        final Person office = new Person("office", "Muster", "Marlene", "muster@example.org");
        when(personService.getPersonByUsername("office")).thenReturn(Optional.of(office));
        final Instant lastModifiedAt = Instant.parse("2026-11-06T10:00:00Z");
        final CompanyClosureDTO christmasEve = new CompanyClosureDTO(12, 24, "companyclosure.name.christmasEve", null, lastModifiedAt, "office", List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.FULL, CHRISTMAS_EVE, CHRISTMAS_EVE, LocalDate.of(2027, JANUARY, 1), lastModifiedAt, "office", null)), null, null, null);

        sut.restore(List.of(christmasEve), Map.of());

        verify(companyClosureImportService).importCompanyClosure(closureCaptor.capture(), versionsCaptor.capture());
        assertThat(closureCaptor.getValue())
            .extracting(CompanyClosureEntity::getLastModifiedAt, CompanyClosureEntity::getLastModifiedBy)
            .containsExactly(lastModifiedAt, office);
        assertThat(versionsCaptor.getValue())
            .extracting(CompanyClosureVersionEntity::getLastModifiedAt, CompanyClosureVersionEntity::getLastModifiedBy)
            .containsExactly(tuple(lastModifiedAt, office));
    }

    @Test
    void restoresWithoutLastModifierWhenThePersonIsMissing() {
        importAssignsIds();
        when(personService.getPersonByUsername("deleted")).thenReturn(Optional.empty());
        final Instant lastModifiedAt = Instant.parse("2026-11-06T10:00:00Z");
        final CompanyClosureDTO christmasEve = new CompanyClosureDTO(12, 24, "companyclosure.name.christmasEve", null, null, null, List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.FULL, CHRISTMAS_EVE, CHRISTMAS_EVE, LocalDate.of(2027, JANUARY, 1), lastModifiedAt, "deleted", null)), null, null, null);

        sut.restore(List.of(christmasEve), Map.of());

        verify(companyClosureImportService).importCompanyClosure(closureCaptor.capture(), versionsCaptor.capture());
        assertThat(versionsCaptor.getValue())
            .extracting(CompanyClosureVersionEntity::getLastModifiedAt, CompanyClosureVersionEntity::getLastModifiedBy)
            .containsExactly(tuple(lastModifiedAt, null));
    }

    @Test
    void restoresVacationTypeOfVersionAndMapsClosureIds() {
        importAssignsIds();
        final CompanyClosureDTO christmasEve = new CompanyClosureDTO(null, null, "companyclosure.name.christmasEve", null, null, null, List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.FULL, CHRISTMAS_EVE, CHRISTMAS_EVE, null, null, null, 5L)), 1L, List.of(), null);

        final Map<Long, Long> newClosureIdByOldId = sut.restore(List.of(christmasEve), Map.of(5L, 55L));

        verify(companyClosureImportService).importCompanyClosure(closureCaptor.capture(), versionsCaptor.capture());
        assertThat(versionsCaptor.getValue()).extracting(CompanyClosureVersionEntity::getVacationTypeId).containsExactly(55L);
        assertThat(newClosureIdByOldId).containsExactly(Map.entry(1L, closureCaptor.getValue().getId()));
    }

    @Test
    void restoresVersionWithoutVacationTypeAndBackupWithoutClosureIds() {
        importAssignsIds();
        final CompanyClosureDTO christmasEve = new CompanyClosureDTO(12, 24, "companyclosure.name.christmasEve", null, null, null, List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.FULL, CHRISTMAS_EVE, CHRISTMAS_EVE, null, null, null, null)), null, null, null);

        final Map<Long, Long> newClosureIdByOldId = sut.restore(List.of(christmasEve), Map.of(5L, 55L));

        verify(companyClosureImportService).importCompanyClosure(closureCaptor.capture(), versionsCaptor.capture());
        assertThat(versionsCaptor.getValue()).extracting(CompanyClosureVersionEntity::getVacationTypeId).containsOnlyNulls();
        assertThat(newClosureIdByOldId).isEmpty();
    }

    @Test
    void restoresExcludedPersonsOfRestoredPersons() {
        importAssignsIds();
        final Person marlene = new Person("marlene", "Muster", "Marlene", "muster@example.org");
        marlene.setId(7L);
        when(personService.getPersonByUsername("marlene")).thenReturn(Optional.of(marlene));
        when(personService.getPersonByUsername("deleted")).thenReturn(Optional.empty());
        final CompanyClosureDTO christmasEve = new CompanyClosureDTO(12, 24, "companyclosure.name.christmasEve", null, null, null, List.of(
            new CompanyClosureVersionDTO(DayLengthDTO.FULL, CHRISTMAS_EVE, CHRISTMAS_EVE, null, null, null, null)), 1L, List.of(), List.of(
            new CompanyClosureExcludedPersonDTO("marlene", LocalDate.of(2026, JANUARY, 1), null),
            new CompanyClosureExcludedPersonDTO("deleted", LocalDate.of(2026, JANUARY, 1), null)));

        sut.restore(List.of(christmasEve), Map.of());

        final ArgumentCaptor<List<CompanyClosureExcludedPersonEntity>> captor = ArgumentCaptor.captor();
        verify(companyClosureImportService).importExcludedPersons(captor.capture());
        assertThat(captor.getValue())
            .extracting(CompanyClosureExcludedPersonEntity::getCompanyClosureId, CompanyClosureExcludedPersonEntity::getPersonId, CompanyClosureExcludedPersonEntity::getExcludedFrom, CompanyClosureExcludedPersonEntity::getExcludedUntil)
            .containsExactly(tuple(101L, 7L, LocalDate.of(2026, JANUARY, 1), null));
    }

    @Test
    void restoresExceptionsWithNewIds() {
        final Person marlene = new Person("marlene", "Muster", "Marlene", "muster@example.org");
        marlene.setId(7L);
        when(personService.getPersonByUsername("marlene")).thenReturn(Optional.of(marlene));
        when(personService.getPersonByUsername("deleted")).thenReturn(Optional.empty());
        final CompanyClosureDTO christmasEve = new CompanyClosureDTO(null, null, "companyclosure.name.christmasEve", null, null, null, List.of(), 1L, List.of(
            new CompanyClosureExceptionDTO("marlene", 2026, 10L),
            new CompanyClosureExceptionDTO("marlene", 2027, 11L),
            new CompanyClosureExceptionDTO("deleted", 2026, 10L)), null);
        final CompanyClosureDTO withoutExceptions = new CompanyClosureDTO(12, 24, "companyclosure.name.newYearsEve", null, null, null, List.of(), null, null, null);

        sut.restoreExceptions(List.of(christmasEve, withoutExceptions), Map.of(1L, 101L), Map.of(10L, 1010L));

        final ArgumentCaptor<CompanyClosureExceptionEntity> captor = ArgumentCaptor.forClass(CompanyClosureExceptionEntity.class);
        verify(companyClosureExceptionImportService).importException(captor.capture());
        assertThat(captor.getValue())
            .extracting(CompanyClosureExceptionEntity::getCompanyClosureId, CompanyClosureExceptionEntity::getPersonId, CompanyClosureExceptionEntity::getOccurrenceYear, CompanyClosureExceptionEntity::getApplicationId)
            .containsExactly(101L, 7L, 2026, 1010L);
    }

    private void importAssignsIds() {
        when(companyClosureImportService.importCompanyClosure(any(), any())).thenAnswer(invocation -> {
            final CompanyClosureEntity closure = invocation.getArgument(0);
            closure.setId(101L);
            return closure;
        });
    }
}
