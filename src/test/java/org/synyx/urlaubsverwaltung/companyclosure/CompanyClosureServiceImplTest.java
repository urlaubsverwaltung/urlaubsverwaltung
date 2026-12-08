package org.synyx.urlaubsverwaltung.companyclosure;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.synyx.urlaubsverwaltung.application.vacationtype.ProvidedVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonDeletedEvent;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static java.time.Month.DECEMBER;
import static java.time.Month.FEBRUARY;
import static java.time.Month.JANUARY;
import static java.time.Month.JULY;
import static java.time.Month.MARCH;
import static java.time.Month.MAY;
import static java.time.Month.NOVEMBER;
import static java.util.Locale.ENGLISH;
import static java.util.Locale.GERMAN;
import static java.util.Locale.forLanguageTag;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.OTHER;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

@ExtendWith(MockitoExtension.class)
class CompanyClosureServiceImplTest {

    private static final MonthDay CHRISTMAS_EVE = MonthDay.of(DECEMBER, 24);
    private static final CompanyClosurePeriod CHRISTMAS_EVE_PERIOD = CompanyClosurePeriod.of(CHRISTMAS_EVE);
    private static final CompanyClosurePeriod BETWEEN_THE_YEARS = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30));
    private static final Long CHRISTMAS_EVE_ID = 1L;
    private static final Person MODIFIER = modifier();

    private CompanyClosureServiceImpl sut;

    @Mock
    private CompanyClosureRepository companyClosureRepository;
    @Mock
    private CompanyClosureVersionRepository companyClosureVersionRepository;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private MessageSource messageSource;
    @Mock
    private VacationTypeService vacationTypeService;
    @Mock
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        final Clock clock = Clock.fixed(LocalDate.of(2026, NOVEMBER, 6).atStartOfDay(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"));
        sut = new CompanyClosureServiceImpl(companyClosureRepository, companyClosureVersionRepository, clock, applicationEventPublisher, messageSource, vacationTypeService, entityManager);
    }

    @Test
    void returnsClosureOfEveryYearInRange() {
        givenChristmasEve(version(NOON, null));

        assertThat(sut.getCompanyClosures(LocalDate.of(2025, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31)))
            .extracting(CompanyClosure::date, CompanyClosure::dayLength)
            .containsExactly(
                tuple(LocalDate.of(2025, DECEMBER, 24), NOON),
                tuple(LocalDate.of(2026, DECEMBER, 24), NOON));
    }

    @Test
    void getCompanyClosuresLeavesOutTypedDays() {
        final CompanyClosureVersionEntity typed = version(NOON, null);
        typed.setVacationTypeId(42L);
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(typed));

        assertThat(sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 24), LocalDate.of(2026, DECEMBER, 24))).isEmpty();
    }

    @Test
    void startedVersionKeepsItsType() {
        final CompanyClosureVersionEntity started = version(NOON, LocalDate.of(2026, JANUARY, 1));
        started.setVacationTypeId(42L);
        givenChristmasEveToChange(started);

        final Map<LocalDate, CompanyClosureVersion> changes = Map.of(LocalDate.of(2026, JANUARY, 1), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, NOON, LocalDate.of(2026, JANUARY, 1), null));
        assertThatIllegalArgumentException().isThrownBy(() -> sut.updateCompanyClosure(CHRISTMAS_EVE_ID, changes, null, null, MODIFIER));
    }

    @Test
    void addVersionKeepsTypeOfStartedVersion() {
        final CompanyClosureVersionEntity started = version(NOON, LocalDate.of(2026, JANUARY, 1));
        started.setVacationTypeId(42L);
        givenChristmasEveToChange(started);

        final CompanyClosureVersion untyped = new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, FULL, LocalDate.of(2026, JANUARY, 1), null);
        assertThatIllegalArgumentException().isThrownBy(() -> sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), untyped, null, MODIFIER));
    }

    @Test
    void startedVersionCannotGetATypeOfAnotherCategory() {
        final CompanyClosureVersionEntity started = version(NOON, LocalDate.of(2026, JANUARY, 1));
        started.setVacationTypeId(42L);
        givenChristmasEveToChange(started);
        when(vacationTypeService.getById(43L)).thenReturn(Optional.of(ProvidedVacationType.builder(messageSource).id(43L).category(OTHER).build()));

        final Map<LocalDate, CompanyClosureVersion> changes = Map.of(LocalDate.of(2026, JANUARY, 1), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, NOON, LocalDate.of(2026, JANUARY, 1), 43L));
        assertThatIllegalArgumentException().isThrownBy(() -> sut.updateCompanyClosure(CHRISTMAS_EVE_ID, changes, null, null, MODIFIER));
    }

    @Test
    void startedVersionMayGetAnotherHolidayType() {
        final CompanyClosureVersionEntity started = version(NOON, LocalDate.of(2026, JANUARY, 1));
        started.setVacationTypeId(42L);
        givenChristmasEveToChange(started);
        when(vacationTypeService.getById(43L)).thenReturn(Optional.of(ProvidedVacationType.builder(messageSource).id(43L).category(HOLIDAY).build()));

        final Map<LocalDate, CompanyClosureVersion> changes = Map.of(LocalDate.of(2026, JANUARY, 1), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, NOON, LocalDate.of(2026, JANUARY, 1), 43L));
        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, changes, null, null, MODIFIER);

        assertThat(started.getVacationTypeId()).isEqualTo(43L);
    }

    @Test
    void plannedVersionMayLoseItsType() {
        final CompanyClosureVersionEntity planned = version(NOON, LocalDate.of(2027, JANUARY, 1));
        planned.setVacationTypeId(42L);
        givenChristmasEveToChange(planned);

        final Map<LocalDate, CompanyClosureVersion> changes = Map.of(LocalDate.of(2027, JANUARY, 1), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, NOON, LocalDate.of(2027, JANUARY, 1), null));
        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, changes, null, null, MODIFIER);

        assertThat(planned.getVacationTypeId()).isNull();
    }

    @Test
    void resolvesNameForTheRequestedLocale() {
        givenChristmasEve(version(NOON, null));
        when(messageSource.getMessage("companyclosure.name.christmasEve", new Object[]{}, null, GERMAN)).thenReturn("Heiligabend");
        when(messageSource.getMessage("companyclosure.name.christmasEve", new Object[]{}, null, ENGLISH)).thenReturn("Christmas Eve");

        final List<CompanyClosure> actual = sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 24), LocalDate.of(2026, DECEMBER, 24));

        assertThat(actual).hasSize(1);
        assertThat(actual.getFirst().name(GERMAN)).isEqualTo("Heiligabend");
        assertThat(actual.getFirst().name(ENGLISH)).isEqualTo("Christmas Eve");
    }

    @Test
    void fallsBackToGenericNameForUnknownMessageKey() {
        givenChristmasEve(version(NOON, null));
        when(messageSource.getMessage("companyclosure.name.christmasEve", new Object[]{}, null, ENGLISH)).thenReturn(null);
        when(messageSource.getMessage("absences.overview.company-closure", new Object[]{}, ENGLISH)).thenReturn("Company closure");

        final List<CompanyClosure> actual = sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 24), LocalDate.of(2026, DECEMBER, 24));

        assertThat(actual).hasSize(1);
        assertThat(actual.getFirst().name(ENGLISH)).isEqualTo("Company closure");
    }

    @Test
    void namesGivenByUserAreUsedPerLocale() {
        final CompanyClosureEntity christmasEve = christmasEveEntity();
        christmasEve.setNameByLocale(Map.of(GERMAN, "Weihnachtsruhe", ENGLISH, "Christmas break"));
        when(companyClosureRepository.findAll()).thenReturn(List.of(christmasEve));
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(version(NOON, null)));

        final List<CompanyClosure> actual = sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 24), LocalDate.of(2026, DECEMBER, 24));

        assertThat(actual).hasSize(1);
        assertThat(actual.getFirst().name(GERMAN)).isEqualTo("Weihnachtsruhe");
        assertThat(actual.getFirst().name(ENGLISH)).isEqualTo("Christmas break");
        verifyNoInteractions(messageSource);
    }

    @Test
    void nameGivenByUserFallsBackToLanguageOfLocale() {
        final CompanyClosureEntity christmasEve = christmasEveEntity();
        christmasEve.setNameByLocale(Map.of(GERMAN, "Weihnachtsruhe"));
        when(companyClosureRepository.findAll()).thenReturn(List.of(christmasEve));
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(version(NOON, null)));

        final List<CompanyClosure> actual = sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 24), LocalDate.of(2026, DECEMBER, 24));

        assertThat(actual).hasSize(1);
        assertThat(actual.getFirst().name(forLanguageTag("de-AT"))).isEqualTo("Weihnachtsruhe");
        verifyNoInteractions(messageSource);
    }

    @Test
    void languageWithoutNameGivenByUserShowsGenericName() {
        final CompanyClosureEntity christmasEve = christmasEveEntity();
        christmasEve.setNameByLocale(Map.of(GERMAN, "Weihnachtsruhe", ENGLISH, " "));
        when(companyClosureRepository.findAll()).thenReturn(List.of(christmasEve));
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(version(NOON, null)));
        when(messageSource.getMessage("absences.overview.company-closure", new Object[]{}, ENGLISH)).thenReturn("Company closure");

        final List<CompanyClosure> actual = sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 24), LocalDate.of(2026, DECEMBER, 24));

        assertThat(actual).hasSize(1);
        assertThat(actual.getFirst().name(ENGLISH)).isEqualTo("Company closure");
    }

    @Test
    void fallsBackToGenericNameWithoutNameAndMessageKey() {
        final CompanyClosureEntity christmasEve = christmasEveEntity();
        christmasEve.setMessageKey(null);
        when(companyClosureRepository.findAll()).thenReturn(List.of(christmasEve));
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(version(NOON, null)));
        when(messageSource.getMessage("absences.overview.company-closure", new Object[]{}, ENGLISH)).thenReturn("Company closure");

        final List<CompanyClosure> actual = sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 24), LocalDate.of(2026, DECEMBER, 24));

        assertThat(actual).hasSize(1);
        assertThat(actual.getFirst().name(ENGLISH)).isEqualTo("Company closure");
    }

    @Test
    void returnsEveryDayOfPeriod() {
        givenChristmasEve(version(BETWEEN_THE_YEARS, FULL, null));

        assertThat(sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 1), LocalDate.of(2026, DECEMBER, 31)))
            .extracting(CompanyClosure::date, CompanyClosure::dayLength)
            .containsExactly(
                tuple(LocalDate.of(2026, DECEMBER, 27), FULL),
                tuple(LocalDate.of(2026, DECEMBER, 28), FULL),
                tuple(LocalDate.of(2026, DECEMBER, 29), FULL),
                tuple(LocalDate.of(2026, DECEMBER, 30), FULL));
    }

    @Test
    void returnsDaysOfPeriodOverNewYearInRangeStartingOnFirstOfJanuary() {
        givenChristmasEve(version(new CompanyClosurePeriod(CHRISTMAS_EVE, MonthDay.of(JANUARY, 6)), FULL, null));

        assertThat(sut.getCompanyClosures(LocalDate.of(2027, JANUARY, 1), LocalDate.of(2027, JANUARY, 10)))
            .extracting(CompanyClosure::date)
            .containsExactly(
                LocalDate.of(2027, JANUARY, 1),
                LocalDate.of(2027, JANUARY, 2),
                LocalDate.of(2027, JANUARY, 3),
                LocalDate.of(2027, JANUARY, 4),
                LocalDate.of(2027, JANUARY, 5),
                LocalDate.of(2027, JANUARY, 6));
    }

    @Test
    void newVersionDecidesDaysOfPeriodOverNewYearFromItsValidFrom() {
        givenChristmasEve(
            version(new CompanyClosurePeriod(CHRISTMAS_EVE, MonthDay.of(JANUARY, 6)), FULL, null),
            version(BETWEEN_THE_YEARS, FULL, LocalDate.of(2027, JANUARY, 1)));

        assertThat(sut.getCompanyClosures(LocalDate.of(2026, DECEMBER, 20), LocalDate.of(2027, JANUARY, 10)))
            .extracting(CompanyClosure::date)
            .containsExactly(
                LocalDate.of(2026, DECEMBER, 24),
                LocalDate.of(2026, DECEMBER, 25),
                LocalDate.of(2026, DECEMBER, 26),
                LocalDate.of(2026, DECEMBER, 27),
                LocalDate.of(2026, DECEMBER, 28),
                LocalDate.of(2026, DECEMBER, 29),
                LocalDate.of(2026, DECEMBER, 30),
                LocalDate.of(2026, DECEMBER, 31));
    }

    @Test
    void periodOverEndOfFebruaryContainsLeapDayInLeapYearsOnly() {
        givenChristmasEve(version(new CompanyClosurePeriod(MonthDay.of(FEBRUARY, 28), MonthDay.of(MARCH, 1)), FULL, null));

        assertThat(sut.getCompanyClosures(LocalDate.of(2027, JANUARY, 1), LocalDate.of(2028, DECEMBER, 31)))
            .extracting(CompanyClosure::date)
            .containsExactly(
                LocalDate.of(2027, FEBRUARY, 28),
                LocalDate.of(2027, MARCH, 1),
                LocalDate.of(2028, FEBRUARY, 28),
                LocalDate.of(2028, FEBRUARY, 29),
                LocalDate.of(2028, MARCH, 1));
    }

    @Test
    void olderYearsKeepTheVersionValidThen() {
        givenChristmasEve(version(NOON, null), version(FULL, LocalDate.of(2026, NOVEMBER, 6)));

        assertThat(sut.getCompanyClosures(LocalDate.of(2025, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31)))
            .extracting(CompanyClosure::date, CompanyClosure::dayLength)
            .containsExactly(
                tuple(LocalDate.of(2025, DECEMBER, 24), NOON),
                tuple(LocalDate.of(2026, DECEMBER, 24), FULL));
    }

    @Test
    void skipsClosureQueryWhenNoClosureDayInRange() {
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(version(NOON, null)));

        assertThat(sut.getCompanyClosures(LocalDate.of(2026, MARCH, 1), LocalDate.of(2026, MARCH, 31))).isEmpty();

        verifyNoInteractions(companyClosureRepository);
    }

    @Test
    void zeroVersionMeansNoClosure() {
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(version(NOON, null), version(ZERO, LocalDate.of(2026, NOVEMBER, 6))));

        assertThat(sut.getCompanyClosures(LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, DECEMBER, 31))).isEmpty();
    }

    @Test
    void rejectsTooLongRange() {
        final LocalDate from = LocalDate.of(1000, JANUARY, 1);
        final LocalDate to = LocalDate.of(2026, JANUARY, 1);
        assertThatIllegalArgumentException().isThrownBy(() -> sut.getCompanyClosures(from, to));
    }

    @Test
    void rejectsValidFromBeforeCurrentYear() {
        final LocalDate validFrom = LocalDate.of(2025, DECEMBER, 31);
        assertThatIllegalArgumentException().isThrownBy(() -> sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, FULL, validFrom), null, MODIFIER));
        verifyNoInteractions(companyClosureVersionRepository, applicationEventPublisher);
    }

    @Test
    void allowsValidFromAtStartOfCurrentYear() {
        givenChristmasEveToChange(version(NOON, null));

        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, FULL, LocalDate.of(2026, JANUARY, 1)), null, MODIFIER);

        verify(companyClosureVersionRepository).save(any(CompanyClosureVersionEntity.class));
        verify(applicationEventPublisher).publishEvent(new CompanyClosureChangedEvent(CHRISTMAS_EVE_ID));
    }

    @Test
    void replacesVersionWithSameValidFrom() {
        final LocalDate validFrom = LocalDate.of(2026, NOVEMBER, 6);
        final CompanyClosureVersionEntity existing = version(NOON, validFrom);
        givenChristmasEveToChange(version(NOON, null), existing);

        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, FULL, validFrom), null, MODIFIER);

        assertThat(existing.getDayLength()).isEqualTo(FULL);
        assertThat(existing.getLastModifiedAt()).isEqualTo(Instant.parse("2026-11-06T00:00:00Z"));
        assertThat(existing.getLastModifiedById()).isEqualTo(MODIFIER.getId());
        verify(companyClosureVersionRepository).save(existing);
        verify(applicationEventPublisher).publishEvent(new CompanyClosureChangedEvent(CHRISTMAS_EVE_ID));
    }

    @Test
    void unchangedValueSavesNothing() {
        givenChristmasEveToChange(version(NOON, null));

        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, NOON, LocalDate.of(2026, NOVEMBER, 6)), null, MODIFIER);

        verify(companyClosureVersionRepository, never()).save(any());
        verifyNoInteractions(applicationEventPublisher);
    }

    @Test
    void changedPeriodIsANewVersion() {
        givenChristmasEveToChange(version(NOON, null));

        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, LocalDate.of(2026, NOVEMBER, 6)), null, MODIFIER);

        final ArgumentCaptor<CompanyClosureVersionEntity> versionCaptor = ArgumentCaptor.forClass(CompanyClosureVersionEntity.class);
        verify(companyClosureVersionRepository).save(versionCaptor.capture());
        assertThat(versionCaptor.getValue())
            .extracting(CompanyClosureVersionEntity::getPeriod, CompanyClosureVersionEntity::getValidFrom)
            .containsExactly(BETWEEN_THE_YEARS, LocalDate.of(2026, NOVEMBER, 6));
    }

    @Test
    void rejectsHalfDayForPeriodOfSeveralDays() {
        final LocalDate validFrom = LocalDate.of(2026, NOVEMBER, 6);

        assertThatIllegalArgumentException().isThrownBy(() -> sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), new CompanyClosureVersion(BETWEEN_THE_YEARS, MORNING, validFrom), null, MODIFIER));
        verifyNoInteractions(companyClosureVersionRepository, applicationEventPublisher);
    }

    @Test
    void rejectsChangeOverlappingOtherClosure() {
        final CompanyClosureVersionEntity newYearsEve = version(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31)), NOON, null);
        newYearsEve.setCompanyClosureId(2L);
        givenStoredVersions(version(NOON, null), newYearsEve);
        when(companyClosureRepository.findById(CHRISTMAS_EVE_ID)).thenReturn(Optional.of(christmasEveEntity()));
        final CompanyClosurePeriod untilNewYear = new CompanyClosurePeriod(CHRISTMAS_EVE, MonthDay.of(JANUARY, 1));
        final LocalDate validFrom = LocalDate.of(2026, NOVEMBER, 6);

        assertThatIllegalArgumentException().isThrownBy(() -> sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), new CompanyClosureVersion(untilNewYear, FULL, validFrom), null, MODIFIER));
        verifyNoInteractions(applicationEventPublisher);
    }

    @Test
    void rejectsUnknownId() {
        final LocalDate validFrom = LocalDate.of(2026, NOVEMBER, 6);

        assertThatIllegalArgumentException().isThrownBy(() -> sut.updateCompanyClosure(99L, Map.of(), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, FULL, validFrom), null, MODIFIER));
        verify(companyClosureVersionRepository, never()).save(any());
    }

    @Test
    void lastModifierOfVersionAtIsTheOneOfTheVersionValidAtTheDate() {
        final CompanyClosureVersionEntity initial = version(NOON, null);
        final CompanyClosureVersionEntity changed = version(FULL, LocalDate.of(2026, NOVEMBER, 6));
        changed.setLastModifiedById(MODIFIER.getId());
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(initial, changed));

        assertThat(sut.lastModifierOfVersionAt(CHRISTMAS_EVE_ID, LocalDate.of(2026, DECEMBER, 24))).contains(MODIFIER.getIdAsPersonId());
        assertThat(sut.lastModifierOfVersionAt(CHRISTMAS_EVE_ID, LocalDate.of(2026, NOVEMBER, 5))).isEmpty();
    }

    @Test
    void newVersionRecordsTheModifier() {
        givenChristmasEveToChange(version(NOON, null));

        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, FULL, LocalDate.of(2026, NOVEMBER, 6)), null, MODIFIER);

        final ArgumentCaptor<CompanyClosureVersionEntity> versionCaptor = ArgumentCaptor.forClass(CompanyClosureVersionEntity.class);
        verify(companyClosureVersionRepository).save(versionCaptor.capture());
        assertThat(versionCaptor.getValue())
            .extracting(CompanyClosureVersionEntity::getLastModifiedAt, CompanyClosureVersionEntity::getLastModifiedById)
            .containsExactly(Instant.parse("2026-11-06T00:00:00Z"), MODIFIER.getId());
    }

    @Test
    void forgetsDeletedModifierAndKeepsTheClosures() {
        final CompanyClosureEntity closure = christmasEveEntity();
        closure.setLastModifiedById(MODIFIER.getId());
        final CompanyClosureVersionEntity version = version(FULL, LocalDate.of(2026, NOVEMBER, 6));
        version.setLastModifiedById(MODIFIER.getId());
        when(companyClosureRepository.findByLastModifiedById(MODIFIER.getId())).thenReturn(List.of(closure));
        when(companyClosureVersionRepository.findByLastModifiedById(MODIFIER.getId())).thenReturn(List.of(version));

        sut.forgetDeletedModifier(new PersonDeletedEvent(MODIFIER));

        assertThat(closure.getLastModifiedById()).isNull();
        assertThat(version.getLastModifiedById()).isNull();
        verify(companyClosureRepository).saveAll(List.of(closure));
        verify(companyClosureVersionRepository).saveAll(List.of(version));
        verify(companyClosureRepository, never()).delete(any());
        verify(companyClosureVersionRepository, never()).delete(any());
    }

    @Test
    void createsDefaultsOnInitialSettings() {
        when(companyClosureRepository.findAll()).thenReturn(List.of());
        when(companyClosureRepository.save(any(CompanyClosureEntity.class))).thenAnswer(returnsFirstArg());

        sut.createDefaults();

        final ArgumentCaptor<CompanyClosureEntity> entityCaptor = ArgumentCaptor.forClass(CompanyClosureEntity.class);
        verify(companyClosureRepository, times(2)).save(entityCaptor.capture());
        assertThat(entityCaptor.getAllValues())
            .extracting(CompanyClosureEntity::getMonth, CompanyClosureEntity::getDayOfMonth, CompanyClosureEntity::getMessageKey)
            .containsExactlyInAnyOrder(
                tuple(12, 24, "companyclosure.name.christmasEve"),
                tuple(12, 31, "companyclosure.name.newYearsEve"));
        final ArgumentCaptor<CompanyClosureVersionEntity> versionCaptor = ArgumentCaptor.forClass(CompanyClosureVersionEntity.class);
        verify(companyClosureVersionRepository, times(2)).save(versionCaptor.capture());
        assertThat(versionCaptor.getAllValues())
            .extracting(CompanyClosureVersionEntity::getPeriod)
            .containsExactlyInAnyOrder(CHRISTMAS_EVE_PERIOD, CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31)));
        verify(applicationEventPublisher, times(2)).publishEvent(any(CompanyClosureChangedEvent.class));
    }

    @Test
    void createsNoDefaultsWithExistingEntries() {
        when(companyClosureRepository.findAll()).thenReturn(List.of(christmasEveEntity()));

        sut.createDefaults();

        verify(companyClosureRepository, never()).save(any());
    }

    @Test
    void createsEntryWithFirstVersion() {
        when(companyClosureRepository.save(any(CompanyClosureEntity.class))).thenAnswer(invocation -> {
            final CompanyClosureEntity entity = invocation.getArgument(0);
            entity.setId(2L);
            return entity;
        });
        final LocalDate validFrom = LocalDate.of(2026, NOVEMBER, 6);

        sut.createCompanyClosure(BETWEEN_THE_YEARS, Map.of(GERMAN, " Zwischen den Jahren ", ENGLISH, ""), FULL, validFrom, null, MODIFIER);

        final ArgumentCaptor<CompanyClosureEntity> entityCaptor = ArgumentCaptor.forClass(CompanyClosureEntity.class);
        verify(companyClosureRepository).save(entityCaptor.capture());
        assertThat(entityCaptor.getValue())
            .extracting(CompanyClosureEntity::getMonth, CompanyClosureEntity::getDayOfMonth, CompanyClosureEntity::getNameByLocale, CompanyClosureEntity::getMessageKey)
            .containsExactly(12, 27, Map.of(GERMAN, "Zwischen den Jahren"), null);
        assertThat(entityCaptor.getValue())
            .extracting(CompanyClosureEntity::getLastModifiedAt, CompanyClosureEntity::getLastModifiedById)
            .containsExactly(Instant.parse("2026-11-06T00:00:00Z"), MODIFIER.getId());

        final ArgumentCaptor<CompanyClosureVersionEntity> versionCaptor = ArgumentCaptor.forClass(CompanyClosureVersionEntity.class);
        verify(companyClosureVersionRepository).save(versionCaptor.capture());
        assertThat(versionCaptor.getValue())
            .extracting(CompanyClosureVersionEntity::getCompanyClosureId, CompanyClosureVersionEntity::getPeriod, CompanyClosureVersionEntity::getDayLength, CompanyClosureVersionEntity::getValidFrom)
            .containsExactly(2L, BETWEEN_THE_YEARS, FULL, validFrom);
        assertThat(versionCaptor.getValue())
            .extracting(CompanyClosureVersionEntity::getLastModifiedAt, CompanyClosureVersionEntity::getLastModifiedById)
            .containsExactly(Instant.parse("2026-11-06T00:00:00Z"), MODIFIER.getId());

        verify(applicationEventPublisher).publishEvent(new CompanyClosureChangedEvent(2L));
    }

    @Test
    void rejectsCreationOverlappingOtherClosure() {
        givenStoredVersions(version(NOON, null));
        when(companyClosureRepository.save(any(CompanyClosureEntity.class))).thenAnswer(invocation -> {
            final CompanyClosureEntity entity = invocation.getArgument(0);
            entity.setId(2L);
            return entity;
        });
        final CompanyClosurePeriod christmas = new CompanyClosurePeriod(MonthDay.of(DECEMBER, 23), MonthDay.of(DECEMBER, 26));
        final LocalDate validFrom = LocalDate.of(2026, NOVEMBER, 6);
        final Map<Locale, String> names = Map.of(GERMAN, "Weihnachten");

        assertThatIllegalArgumentException().isThrownBy(() -> sut.createCompanyClosure(christmas, names, FULL, validFrom, null, MODIFIER));
        verifyNoInteractions(applicationEventPublisher);
    }

    @Test
    void rejectsLeapDayAsStartOrEnd() {
        final CompanyClosurePeriod startingOnLeapDay = new CompanyClosurePeriod(MonthDay.of(FEBRUARY, 29), MonthDay.of(MARCH, 2));
        final CompanyClosurePeriod endingOnLeapDay = new CompanyClosurePeriod(MonthDay.of(FEBRUARY, 27), MonthDay.of(FEBRUARY, 29));
        final LocalDate validFrom = LocalDate.of(2026, NOVEMBER, 6);
        final Map<Locale, String> names = Map.of(GERMAN, "Schalttag");

        assertThatIllegalArgumentException().isThrownBy(() -> sut.createCompanyClosure(startingOnLeapDay, names, FULL, validFrom, null, MODIFIER));
        assertThatIllegalArgumentException().isThrownBy(() -> sut.createCompanyClosure(endingOnLeapDay, names, FULL, validFrom, null, MODIFIER));
        verifyNoInteractions(companyClosureRepository, companyClosureVersionRepository, applicationEventPublisher);
    }

    @Test
    void rejectsCreationOfHalfDayForPeriodOfSeveralDays() {
        final LocalDate validFrom = LocalDate.of(2026, NOVEMBER, 6);
        final Map<Locale, String> names = Map.of(GERMAN, "Zwischen den Jahren");

        assertThatIllegalArgumentException().isThrownBy(() -> sut.createCompanyClosure(BETWEEN_THE_YEARS, names, NOON, validFrom, null, MODIFIER));
        verifyNoInteractions(companyClosureRepository, companyClosureVersionRepository, applicationEventPublisher);
    }

    @Test
    void rejectsCreationWithValidFromBeforeCurrentYear() {
        final CompanyClosurePeriod bridgeDay = CompanyClosurePeriod.of(MonthDay.of(MAY, 15));
        final LocalDate validFrom = LocalDate.of(2025, DECEMBER, 31);
        final Map<Locale, String> names = Map.of(GERMAN, "Brückentag");

        assertThatIllegalArgumentException().isThrownBy(() -> sut.createCompanyClosure(bridgeDay, names, FULL, validFrom, null, MODIFIER));
        verifyNoInteractions(companyClosureRepository, companyClosureVersionRepository, applicationEventPublisher);
    }

    @Test
    void rejectsCreationWithoutName() {
        final CompanyClosurePeriod bridgeDay = CompanyClosurePeriod.of(MonthDay.of(MAY, 15));
        final LocalDate validFrom = LocalDate.of(2026, NOVEMBER, 6);
        final Map<Locale, String> names = Map.of(GERMAN, " ");

        assertThatIllegalArgumentException().isThrownBy(() -> sut.createCompanyClosure(bridgeDay, names, FULL, validFrom, null, MODIFIER));
        verifyNoInteractions(companyClosureRepository, companyClosureVersionRepository, applicationEventPublisher);
    }

    @Test
    void changedVersionsRecordTheModifier() {
        final CompanyClosureVersionEntity initial = version(NOON, null);
        final CompanyClosureVersionEntity planned = version(MORNING, LocalDate.of(2027, JANUARY, 1));
        givenChristmasEveToChange(initial, planned);

        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(LocalDate.of(2027, JANUARY, 1), new CompanyClosureVersion(BETWEEN_THE_YEARS, FULL, LocalDate.of(2027, JULY, 1))), null, null, MODIFIER);

        assertThat(planned)
            .extracting(CompanyClosureVersionEntity::getPeriod, CompanyClosureVersionEntity::getDayLength, CompanyClosureVersionEntity::getValidFrom,
                CompanyClosureVersionEntity::getLastModifiedAt, CompanyClosureVersionEntity::getLastModifiedById)
            .containsExactly(BETWEEN_THE_YEARS, FULL, LocalDate.of(2027, JULY, 1), Instant.parse("2026-11-06T00:00:00Z"), MODIFIER.getId());
        assertThat(initial.getLastModifiedById()).isNull();
        assertThat(initial.getLastModifiedAt()).isNull();
    }

    @Test
    void updateChangesVersionsAddsVersionAndRenames() {
        final CompanyClosureVersionEntity planned = version(MORNING, LocalDate.of(2027, JANUARY, 1));
        final CompanyClosureEntity christmasEve = christmasEveEntity();
        when(companyClosureRepository.findById(CHRISTMAS_EVE_ID)).thenReturn(Optional.of(christmasEve));
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(version(NOON, null), planned));

        final Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom = Map.of(LocalDate.of(2027, JANUARY, 1), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, FULL, LocalDate.of(2027, JULY, 1)));
        final CompanyClosureVersion newVersion = new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, ZERO, LocalDate.of(2026, DECEMBER, 1));
        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, changesByOldValidFrom, newVersion, Map.of(GERMAN, "Weihnachten"), MODIFIER);

        assertThat(planned)
            .extracting(CompanyClosureVersionEntity::getDayLength, CompanyClosureVersionEntity::getValidFrom)
            .containsExactly(FULL, LocalDate.of(2027, JULY, 1));
        final ArgumentCaptor<CompanyClosureVersionEntity> versionCaptor = ArgumentCaptor.forClass(CompanyClosureVersionEntity.class);
        verify(companyClosureVersionRepository).save(versionCaptor.capture());
        assertThat(versionCaptor.getValue())
            .extracting(CompanyClosureVersionEntity::getDayLength, CompanyClosureVersionEntity::getValidFrom, CompanyClosureVersionEntity::getLastModifiedById)
            .containsExactly(ZERO, LocalDate.of(2026, DECEMBER, 1), MODIFIER.getId());
        assertThat(christmasEve.getNameByLocale()).isEqualTo(Map.of(GERMAN, "Weihnachten"));
        verify(applicationEventPublisher).publishEvent(new CompanyClosureChangedEvent(CHRISTMAS_EVE_ID));
    }

    @Test
    void updateWithoutNewVersionAndNamesKeepsThem() {
        final CompanyClosureEntity christmasEve = christmasEveEntity();
        when(companyClosureRepository.findById(CHRISTMAS_EVE_ID)).thenReturn(Optional.of(christmasEve));
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(version(NOON, null), version(MORNING, LocalDate.of(2027, JANUARY, 1))));

        final Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom = Map.of(LocalDate.of(2027, JANUARY, 1), new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, FULL, LocalDate.of(2027, JULY, 1)));
        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, changesByOldValidFrom, null, null, MODIFIER);

        verify(companyClosureVersionRepository, never()).save(any());
        verify(companyClosureRepository, never()).save(any());
        assertThat(christmasEve.getNameByLocale()).isNull();
    }

    @Test
    void renamesEntry() {
        final CompanyClosureEntity christmasEve = christmasEveEntity();
        when(companyClosureRepository.findById(CHRISTMAS_EVE_ID)).thenReturn(Optional.of(christmasEve));

        sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), null, Map.of(GERMAN, "Weihnachten", ENGLISH, "Christmas"), MODIFIER);

        assertThat(christmasEve.getNameByLocale()).isEqualTo(Map.of(GERMAN, "Weihnachten", ENGLISH, "Christmas"));
        assertThat(christmasEve.getLastModifiedAt()).isEqualTo(Instant.parse("2026-11-06T00:00:00Z"));
        assertThat(christmasEve.getLastModifiedById()).isEqualTo(MODIFIER.getId());
        assertThat(christmasEve.getMessageKey()).isEqualTo("companyclosure.name.christmasEve");
        verify(companyClosureRepository).save(christmasEve);
    }

    @Test
    void renameRejectsUnknownId() {
        final Map<Locale, String> names = Map.of(GERMAN, "Tag der Arbeit");

        assertThatIllegalArgumentException().isThrownBy(() -> sut.updateCompanyClosure(99L, Map.of(), null, names, MODIFIER));
        verify(companyClosureRepository, never()).save(any());
    }

    @Test
    void renameRejectsMissingName() {
        final Map<Locale, String> names = Map.of(GERMAN, "");

        assertThatIllegalArgumentException().isThrownBy(() -> sut.updateCompanyClosure(CHRISTMAS_EVE_ID, Map.of(), null, names, MODIFIER));
        verify(companyClosureRepository, never()).save(any());
    }

    @Test
    void returnsEntriesWithSortedVersions() {
        final CompanyClosureEntity newYearsEve = new CompanyClosureEntity();
        newYearsEve.setId(3L);
        newYearsEve.setMonth(12);
        newYearsEve.setDayOfMonth(31);
        newYearsEve.setNameByLocale(Map.of(GERMAN, "Silvester"));
        when(companyClosureRepository.findAll()).thenReturn(List.of(newYearsEve, christmasEveEntity()));

        final CompanyClosureVersionEntity newYearsEveVersion = version(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31)), NOON, null);
        newYearsEveVersion.setCompanyClosureId(3L);
        final List<CompanyClosureVersionEntity> versions = List.of(
            version(FULL, LocalDate.of(2026, NOVEMBER, 6)),
            newYearsEveVersion,
            version(ZERO, LocalDate.of(2026, JANUARY, 1)),
            version(NOON, null));
        when(companyClosureVersionRepository.findAll()).thenReturn(versions);

        when(messageSource.getMessage("companyclosure.name.christmasEve", new Object[]{}, null, GERMAN)).thenReturn("Heiligabend");

        final List<CompanyClosureVersion> christmasEveVersions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, ZERO, LocalDate.of(2026, JANUARY, 1)),
            new CompanyClosureVersion(CHRISTMAS_EVE_PERIOD, FULL, LocalDate.of(2026, NOVEMBER, 6)));
        final List<CompanyClosureVersion> newYearsEveVersions = List.of(new CompanyClosureVersion(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31)), NOON, null));
        assertThat(sut.getCompanyClosureEntries())
            .extracting(CompanyClosureEntry::id, entry -> entry.name(GERMAN), CompanyClosureEntry::names, CompanyClosureEntry::versions)
            .containsExactly(
                tuple(CHRISTMAS_EVE_ID, "Heiligabend", Map.of(), christmasEveVersions),
                tuple(3L, "Silvester", Map.of(GERMAN, "Silvester"), newYearsEveVersions));
    }

    private void givenChristmasEve(CompanyClosureVersionEntity... versions) {
        when(companyClosureRepository.findAll()).thenReturn(List.of(christmasEveEntity()));
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(versions));
    }

    private void givenChristmasEveToChange(CompanyClosureVersionEntity... versions) {
        when(companyClosureRepository.findById(CHRISTMAS_EVE_ID)).thenReturn(Optional.of(christmasEveEntity()));
        when(companyClosureVersionRepository.findAll()).thenReturn(List.of(versions));
    }

    private static CompanyClosureEntity christmasEveEntity() {
        final CompanyClosureEntity entity = new CompanyClosureEntity();
        entity.setId(1L);
        entity.setMonth(12);
        entity.setDayOfMonth(24);
        entity.setMessageKey("companyclosure.name.christmasEve");
        return entity;
    }

    /**
     * Stores the given versions and the ones saved by the test, so a check after saving sees them.
     */
    private void givenStoredVersions(CompanyClosureVersionEntity... versions) {
        final List<CompanyClosureVersionEntity> stored = new ArrayList<>(List.of(versions));
        when(companyClosureVersionRepository.findAll()).thenAnswer(invocation -> List.copyOf(stored));
        when(companyClosureVersionRepository.save(any(CompanyClosureVersionEntity.class))).thenAnswer(invocation -> {
            stored.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
    }

    private static CompanyClosureVersionEntity version(DayLength dayLength, LocalDate validFrom) {
        return version(CHRISTMAS_EVE_PERIOD, dayLength, validFrom);
    }

    private static CompanyClosureVersionEntity version(CompanyClosurePeriod period, DayLength dayLength, LocalDate validFrom) {
        final CompanyClosureVersionEntity version = new CompanyClosureVersionEntity();
        version.setCompanyClosureId(CHRISTMAS_EVE_ID);
        version.setPeriod(period);
        version.setDayLength(dayLength);
        version.setValidFrom(validFrom);
        return version;
    }

    private static Person modifier() {
        final Person modifier = new Person("office", "Muster", "Marlene", "muster@example.org");
        modifier.setId(42L);
        return modifier;
    }
}
