package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.Errors;
import org.synyx.urlaubsverwaltung.application.vacationtype.ProvidedVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.blackoutperiod.BlackoutPeriod;
import org.synyx.urlaubsverwaltung.blackoutperiod.BlackoutPeriodService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.Clock;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.time.Month.DECEMBER;
import static java.time.Month.FEBRUARY;
import static java.time.Month.JANUARY;
import static java.time.Month.JUNE;
import static java.time.Month.MAY;
import static java.time.Month.NOVEMBER;
import static java.util.Locale.ENGLISH;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.OTHER;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

@ExtendWith(MockitoExtension.class)
class CompanyClosureFormValidatorTest {

    private static final CompanyClosurePeriod CHRISTMAS_EVE = CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24));

    private CompanyClosureFormValidator sut;

    @Mock
    private CompanyClosureService companyClosureService;

    @Mock
    private BlackoutPeriodService blackoutPeriodService;

    @Mock
    private VacationTypeService vacationTypeService;

    @BeforeEach
    void setUp() {
        final Clock clock = Clock.fixed(LocalDate.of(2026, NOVEMBER, 6).atStartOfDay(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"));
        sut = new CompanyClosureFormValidator(companyClosureService, blackoutPeriodService, vacationTypeService, clock);
    }

    @Test
    void acceptsValidForm() {
        final Errors errors = validateNew(validForm());

        assertThat(errors.hasErrors()).isFalse();
    }

    @Test
    void rejectsValidFromInPreviousYear() {
        final CompanyClosureFormDto form = validForm();
        form.setValidFrom(LocalDate.of(2025, DECEMBER, 31));

        final Errors errors = validateNew(form);

        assertThat(errors.getFieldError("validFrom").getCode()).isEqualTo("company-closure.error.validFrom.previousYear");
    }

    @Test
    void rejectsValidFromMoreThanTwoYearsAhead() {
        final CompanyClosureFormDto form = validForm();
        form.setValidFrom(LocalDate.of(2028, NOVEMBER, 7));

        final Errors errors = validateNew(form);

        assertThat(errors.getFieldError("validFrom").getCode()).isEqualTo("error.entry.tooFarInTheFuture");
    }

    @Test
    void acceptsFirstOfCurrentYear() {
        final CompanyClosureFormDto form = validForm();
        form.setValidFrom(LocalDate.of(2026, JANUARY, 1));

        assertThat(validateNew(form).hasErrors()).isFalse();
    }

    @Test
    void rejectsMissingValidFrom() {
        final CompanyClosureFormDto form = validForm();
        form.setValidFrom(null);

        assertThat(validateNew(form).getFieldError("validFrom").getCode()).isEqualTo("error.entry.mandatory");
    }

    @Test
    void rejectsMissingDayLength() {
        final CompanyClosureFormDto form = validForm();
        form.setDayLength(null);

        assertThat(validateNew(form).getFieldError("dayLength").getCode()).isEqualTo("error.entry.mandatory");
    }

    @Test
    void rejectsBlankNamesInEveryLanguage() {
        final CompanyClosureFormDto form = validForm();
        form.setNames(List.of(new CompanyClosureNameFormDto(GERMAN, "  "), new CompanyClosureNameFormDto(ENGLISH, "")));

        assertThat(validateNew(form).getFieldError("names").getCode()).isEqualTo("company-closure.error.names.mandatory");
    }

    @Test
    void rejectsMissingNames() {
        final CompanyClosureFormDto form = validForm();
        form.setNames(null);

        assertThat(validateNew(form).getFieldError("names").getCode()).isEqualTo("company-closure.error.names.mandatory");
    }

    @Test
    void acceptsNameInOneLanguageOnly() {
        final CompanyClosureFormDto form = validForm();
        form.setNames(List.of(new CompanyClosureNameFormDto(GERMAN, ""), new CompanyClosureNameFormDto(ENGLISH, "Bridge day")));

        assertThat(validateNew(form).hasErrors()).isFalse();
    }

    @Test
    void acceptsLongName() {
        final CompanyClosureFormDto form = validForm();
        form.setNames(List.of(new CompanyClosureNameFormDto(GERMAN, "x".repeat(1000))));

        assertThat(validateNew(form).hasErrors()).isFalse();
    }

    @Test
    void rejectsMissingStartOnCreate() {
        final CompanyClosureFormDto form = validForm();
        form.getPeriod().setStartDay(null);
        form.getPeriod().setStartMonth(null);

        final Errors errors = validateNew(form);

        assertThat(errors.getFieldError("period.startDay").getCode()).isEqualTo("error.entry.mandatory");
        assertThat(errors.getFieldError("period.startMonth").getCode()).isEqualTo("error.entry.mandatory");
    }

    @Test
    void rejectsMissingEndOnCreate() {
        final CompanyClosureFormDto form = validForm();
        form.getPeriod().setEndDay(null);

        assertThat(validateNew(form).getFieldError("period.endDay").getCode()).isEqualTo("error.entry.mandatory");
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 32})
    void rejectsDayOutOfRange(int day) {
        final CompanyClosureFormDto form = validForm();
        form.getPeriod().setStartDay(day);

        final Errors errors = validateNew(form);

        assertThat(errors.getFieldError("period.startDay").getCode()).isEqualTo("company-closure.error.day.range");
        assertThat(errors.hasFieldErrors("period.startMonth")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 13})
    void rejectsMonthOutOfRange(int month) {
        final CompanyClosureFormDto form = validForm();
        form.getPeriod().setEndMonth(month);

        final Errors errors = validateNew(form);

        assertThat(errors.getFieldError("period.endMonth").getCode()).isEqualTo("company-closure.error.month.range");
        assertThat(errors.hasFieldErrors("period.endDay")).isFalse();
    }

    @Test
    void keepsErrorOfDayThatIsNotANumber() {
        final CompanyClosureFormDto form = validForm();
        form.getPeriod().setStartDay(null);
        final Errors errors = new BeanPropertyBindingResult(form, "companyClosure");
        errors.rejectValue("period.startDay", "typeMismatch");

        sut.validateNew(form, errors);

        assertThat(errors.getFieldErrors("period.startDay")).hasSize(1);
        assertThat(errors.getFieldError("period.startDay").getCode()).isEqualTo("typeMismatch");
    }

    @Test
    void rejectsInvalidDate() {
        final CompanyClosureFormDto form = validForm();
        form.getPeriod().setStartDay(31);
        form.getPeriod().setStartMonth(4);

        assertThat(validateNew(form).getFieldError("period.start").getCode()).isEqualTo("company-closure.error.monthDay.invalid");
    }

    @Test
    void rejectsLeapDayAsEnd() {
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(FEBRUARY, 27), MonthDay.of(FEBRUARY, 29)));

        assertThat(validateNew(form).getFieldError("period.end").getCode()).isEqualTo("company-closure.error.monthDay.leapDay");
    }

    @Test
    void rejectsHalfDayForPeriodOfSeveralDays() {
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30)));
        form.setDayLength(NOON);

        assertThat(validateNew(form).getFieldError("dayLength").getCode()).isEqualTo("company-closure.error.dayLength.multiDay");
    }

    @Test
    void acceptsNoClosureForPeriodOfSeveralDays() {
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30)));
        form.setDayLength(ZERO);

        assertThat(validateNew(form).hasErrors()).isFalse();
    }

    @Test
    void rejectsPeriodOverlappingOtherClosureOnCreate() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve(NOON)));
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 23), MonthDay.of(DECEMBER, 26)));

        final Errors errors = validateNew(form);

        assertThat(errors.getFieldError("period").getCode()).isEqualTo("company-closure.error.period.overlap");
        assertThat(errors.getFieldError("period").getArguments()).containsExactly("Heiligabend");
    }

    @Test
    void rejectsPeriodOverlappingOtherClosureThatClosesAgainInLaterYears() {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, LocalDate.of(2026, JANUARY, 1)),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2030, JANUARY, 1)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions)));
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 23), MonthDay.of(DECEMBER, 26)));

        assertThat(validateNew(form).getFieldError("period").getCode()).isEqualTo("company-closure.error.period.overlap");
    }

    @Test
    void rejectsStartAnotherClosureWasCreatedWithAfterItMoved() {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CompanyClosurePeriod.of(MonthDay.of(MAY, 15)), FULL, LocalDate.of(2026, JANUARY, 1)),
            new CompanyClosureVersion(CompanyClosurePeriod.of(MonthDay.of(JUNE, 15)), FULL, LocalDate.of(2026, JUNE, 1)));
        final CompanyClosureEntry moved = new CompanyClosureEntry(1L, locale -> "Brückentag", Map.of(), versions, MonthDay.of(MAY, 15));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(moved));

        final Errors errors = validateNew(validForm());

        assertThat(errors.getFieldError("period.start").getCode()).isEqualTo("company-closure.error.period.start.taken");
        assertThat(errors.getFieldError("period.start").getArguments()).containsExactly("Brückentag");
    }

    @Test
    void acceptsStartOtherThanTheOneAnotherClosureWasCreatedWith() {
        final CompanyClosureVersion version = new CompanyClosureVersion(CompanyClosurePeriod.of(MonthDay.of(MAY, 1)), FULL, LocalDate.of(2026, JANUARY, 1));
        final CompanyClosureEntry other = new CompanyClosureEntry(1L, locale -> "Maifeiertag", Map.of(), List.of(version), MonthDay.of(MAY, 1));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(other));

        assertThat(validateNew(validForm()).hasErrors()).isFalse();
    }

    @Test
    void acceptsPeriodTouchingOtherClosureWithoutClosureFromCurrentYear() {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, LocalDate.of(2026, JANUARY, 1)));
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions)));
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 23), MonthDay.of(DECEMBER, 26)));

        assertThat(validateNew(form).hasErrors()).isFalse();
    }

    @Test
    void acceptsNewDayOnCreate() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(christmasEve(NOON)));

        assertThat(validateNew(validForm()).hasErrors()).isFalse();
    }

    @Test
    void rejectsWhenCompanyWideBlackoutCoversAFutureClosureDay() {
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(
            blackout("Weihnachtssperre", LocalDate.of(2027, DECEMBER, 20), LocalDate.of(2027, DECEMBER, 31), true)));
        final CompanyClosureFormDto form = validForm();
        form.setDayLength(FULL);

        final Errors errors = validateEdit(MonthDay.of(DECEMBER, 24), form);

        assertThat(errors.getGlobalError().getCode()).isEqualTo("company-closure.error.blackout-period");
        assertThat(errors.getGlobalError().getArguments()).containsExactly("Weihnachtssperre");
    }

    @Test
    void rejectsWhenCompanyWideBlackoutSpansYearBoundary() {
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(
            blackout("Jahreswechsel", LocalDate.of(2027, DECEMBER, 20), LocalDate.of(2028, JANUARY, 5), true)));

        final Errors errors = validateEdit(MonthDay.of(JANUARY, 2), validForm());

        assertThat(errors.getGlobalError().getCode()).isEqualTo("company-closure.error.blackout-period");
    }

    @Test
    void rejectsNewDayInsideCompanyWideBlackout() {
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(
            blackout("Weihnachtssperre", LocalDate.of(2027, DECEMBER, 20), LocalDate.of(2027, DECEMBER, 31), true)));
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 22), MonthDay.of(DECEMBER, 22)));

        final Errors errors = validateNew(form);

        assertThat(errors.getGlobalError().getCode()).isEqualTo("company-closure.error.blackout-period");
        assertThat(errors.getGlobalError().getArguments()).containsExactly("Weihnachtssperre");
    }

    @Test
    void rejectsNewPeriodWithCompanyWideBlackoutOnOneOfItsDays() {
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(
            blackout("Inventur", LocalDate.of(2026, DECEMBER, 29), LocalDate.of(2026, DECEMBER, 29), true)));
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 30)));

        assertThat(validateNew(form).getGlobalError().getCode()).isEqualTo("company-closure.error.blackout-period");
    }

    @Test
    void rejectsNewVersionWithPeriodOverlappingOtherClosure() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(newYearsEve()));
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 31)));

        final Errors errors = validateEditAsEntered(christmasEve(NOON), form);

        assertThat(errors.getFieldError("period").getCode()).isEqualTo("company-closure.error.period.overlap");
        assertThat(errors.getFieldError("period").getArguments()).containsExactly("Silvester");
    }

    @Test
    void rejectsOverlapOfAnEditWithoutNamesAsTheImpactIsShownWithoutThem() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(newYearsEve()));
        final CompanyClosureFormDto form = validForm();
        form.setNames(List.of(new CompanyClosureNameFormDto(GERMAN, "")));
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 31)));

        final Errors errors = validateEditAsEntered(christmasEve(NOON), form);

        assertThat(errors.getFieldError("names").getCode()).isEqualTo("company-closure.error.names.mandatory");
        assertThat(errors.getFieldError("period").getCode()).isEqualTo("company-closure.error.period.overlap");
    }

    @Test
    void rejectsChangedVersionWithPeriodOverlappingOtherClosure() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(newYearsEve()));
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1)));
        final CompanyClosureEntry entry = new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions);
        final CompanyClosureVersionFormDto planned = new CompanyClosureVersionFormDto(versions.getLast());
        planned.setPeriod(periodForm(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 31)));
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 24)));
        form.setDayLength(NOON);
        form.setValidFrom(null);
        form.setVersions(List.of(planned));

        final Errors errors = validateEditAsEntered(entry, form);

        assertThat(errors.getFieldError("versions[0].period").getCode()).isEqualTo("company-closure.error.period.overlap");
    }

    @Test
    void rejectsChangedVersionStartingMoreThanTwoYearsAhead() {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1)));
        final CompanyClosureEntry entry = new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions);
        final CompanyClosureVersionFormDto planned = new CompanyClosureVersionFormDto(versions.getLast());
        planned.setValidFrom(LocalDate.of(2028, NOVEMBER, 7));
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 24)));
        form.setDayLength(NOON);
        form.setValidFrom(null);
        form.setVersions(List.of(planned));

        final Errors errors = validateEditAsEntered(entry, form);

        assertThat(errors.getFieldError("versions[0].validFrom").getCode()).isEqualTo("error.entry.tooFarInTheFuture");
    }

    @Test
    void rejectsHalfDayForChangedVersionOfSeveralDays() {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, LocalDate.of(2027, JANUARY, 1)));
        final CompanyClosureEntry entry = new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions);
        final CompanyClosureVersionFormDto planned = new CompanyClosureVersionFormDto(versions.getLast());
        planned.setPeriod(periodForm(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 26)));
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 24)));
        form.setDayLength(NOON);
        form.setValidFrom(null);
        form.setVersions(List.of(planned));

        final Errors errors = validateEditAsEntered(entry, form);

        assertThat(errors.getFieldError("versions[0].dayLength").getCode()).isEqualTo("company-closure.error.dayLength.multiDay");
    }

    @Test
    void allowsDepartmentBlackoutPeriod() {
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(
            blackout("Abteilung", LocalDate.of(2027, DECEMBER, 20), LocalDate.of(2027, DECEMBER, 31), false)));

        assertThat(validateEdit(MonthDay.of(DECEMBER, 24), validForm()).hasErrors()).isFalse();
    }

    @Test
    void allowsBlackoutBeforeValidFrom() {
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(
            blackout("Alt", LocalDate.of(2026, JANUARY, 1), LocalDate.of(2026, JANUARY, 5), true)));
        final CompanyClosureFormDto form = validForm();
        form.setValidFrom(LocalDate.of(2026, NOVEMBER, 6));

        assertThat(validateEdit(MonthDay.of(JANUARY, 2), form).hasErrors()).isFalse();
    }

    @Test
    void allowsZero() {
        final CompanyClosureFormDto form = validForm();
        form.setDayLength(ZERO);

        assertThat(validateEdit(MonthDay.of(DECEMBER, 24), form).hasErrors()).isFalse();
    }

    @Test
    void allowsRenameWhenCompanyWideBlackoutCoversDay() {
        coveringBlackout();

        assertThat(validateEdit(MonthDay.of(DECEMBER, 24), FULL, validForm()).hasErrors()).isFalse();
    }

    @Test
    void allowsUnchangedDayLength() {
        coveringBlackout();
        final CompanyClosureFormDto form = validForm();
        form.setDayLength(NOON);

        assertThat(validateEdit(MonthDay.of(DECEMBER, 24), NOON, form).hasErrors()).isFalse();
    }

    @Test
    void allowsReductionFromFullToNoon() {
        coveringBlackout();
        final CompanyClosureFormDto form = validForm();
        form.setDayLength(NOON);

        assertThat(validateEdit(MonthDay.of(DECEMBER, 24), FULL, form).hasErrors()).isFalse();
    }

    @Test
    void rejectsExtensionFromNoonToFull() {
        coveringBlackout();

        final Errors errors = validateEdit(MonthDay.of(DECEMBER, 24), NOON, validForm());

        assertThat(errors.getGlobalError().getCode()).isEqualTo("company-closure.error.blackout-period");
    }

    @Test
    void ignoresBlackoutInYearsOfTheNextVersion() {
        // FULL from 2026-11-06 only applies until the MORNING version of 2028, the blackout of 2030 is out of reach
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(
            blackout("Weihnachtssperre 2030", LocalDate.of(2030, DECEMBER, 20), LocalDate.of(2030, DECEMBER, 31), true)));

        final Errors errors = validateEdit(christmasEveWithMorningFrom2028(), validForm());

        assertThat(errors.hasErrors()).isFalse();
    }

    @Test
    void rejectsBlackoutBeforeTheNextVersion() {
        coveringBlackout();

        final Errors errors = validateEdit(christmasEveWithMorningFrom2028(), validForm());

        assertThat(errors.getGlobalError().getCode()).isEqualTo("company-closure.error.blackout-period");
    }

    @Test
    void rejectsLaterValidFromThatExtendsTheVersionBeforeIntoTheBlackout() {
        // FULL applies until 2026, moving ZERO from 2027 to 2028 closes 24.12.2027 inside the blackout
        coveringBlackout();
        final CompanyClosureFormDto form = formMovingVersion(LocalDate.of(2027, JANUARY, 1), ZERO, LocalDate.of(2028, JANUARY, 1));

        final Errors errors = validateEdit(christmasEveFullUntil(LocalDate.of(2027, JANUARY, 1)), form);

        assertThat(errors.getGlobalError().getCode()).isEqualTo("company-closure.error.blackout-period");
        assertThat(errors.getGlobalError().getArguments()).containsExactly("Weihnachtssperre");
    }

    @Test
    void allowsMovingAVersionWhenTheDaysInTheBlackoutStayAsTheyAre() {
        // 24.12.2027 is closed already and stays closed, the move only concerns 2028
        coveringBlackout();
        final CompanyClosureFormDto form = formMovingVersion(LocalDate.of(2028, JANUARY, 1), ZERO, LocalDate.of(2028, JUNE, 1));

        final Errors errors = validateEdit(christmasEveFullUntil(LocalDate.of(2028, JANUARY, 1)), form);

        assertThat(errors.hasErrors()).isFalse();
    }

    @Test
    void rejectsTypeRemovedFromStartedVersion() {
        final CompanyClosureEntry entry = typedChristmasEveFrom(LocalDate.of(2026, JANUARY, 1));
        final CompanyClosureFormDto form = formMovingVersion(LocalDate.of(2026, JANUARY, 1), FULL, LocalDate.of(2026, JANUARY, 1));
        form.getVersions().getFirst().setVacationTypeId(null);
        form.setVacationTypeId(42L);

        final Errors errors = validateEditAsEntered(entry, form);

        assertThat(errors.getFieldError("versions[0].vacationTypeId").getCode()).isEqualTo("company-closure.error.vacationType.started");
    }

    @Test
    void rejectsStartedVersionChangedToTypeNotOfCategoryHoliday() {
        givenType(43L, OTHER);
        final CompanyClosureEntry entry = typedChristmasEveFrom(LocalDate.of(2026, JANUARY, 1));
        final CompanyClosureFormDto form = formMovingVersion(LocalDate.of(2026, JANUARY, 1), FULL, LocalDate.of(2026, JANUARY, 1));
        form.getVersions().getFirst().setVacationTypeId(43L);
        form.setVacationTypeId(42L);

        final Errors errors = validateEditAsEntered(entry, form);

        assertThat(errors.getFieldError("versions[0].vacationTypeId").getCode()).isEqualTo("company-closure.error.vacationType.started");
    }

    @Test
    void acceptsStartedVersionKeepingItsTypeThatIsNoLongerOfCategoryHoliday() {
        // the kept type is not looked up, the vacation type service knows no type of category holiday with id 42
        final CompanyClosureEntry entry = typedChristmasEveFrom(LocalDate.of(2026, JANUARY, 1));
        final CompanyClosureFormDto form = formMovingVersion(LocalDate.of(2026, JANUARY, 1), FULL, LocalDate.of(2026, JANUARY, 1));
        form.getVersions().getFirst().setVacationTypeId(42L);
        form.setVacationTypeId(42L);

        assertThat(validateEditAsEntered(entry, form).hasErrors()).isFalse();
    }

    @Test
    void acceptsTypeRemovedFromPlannedVersion() {
        final CompanyClosureFormDto form = unchangedPlannedTypedVersionForm(42L);
        form.getVersions().getFirst().setVacationTypeId(null);

        assertThat(validateEditAsEntered(plannedTypedChristmasEve(42L), form).hasErrors()).isFalse();
    }

    @Test
    void rejectsTypeNotOfCategoryHoliday() {
        givenType(43L, OTHER);
        final CompanyClosureFormDto form = validForm();
        form.setVacationTypeId(43L);

        assertThat(validateNew(form).getFieldError("vacationTypeId").getCode()).isEqualTo("company-closure.error.vacationType.notHoliday");
    }

    @Test
    void rejectsTypeCoveredByCompanyWideBlackout() {
        givenType(42L, HOLIDAY);
        final BlackoutPeriod blackout = blackout("Inventur", LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2026, DECEMBER, 27), true);
        blackout.setAllVacationTypes(true);
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(blackout));

        final Errors errors = validateNew(christmasForm(42L));

        assertThat(errors.getFieldError("vacationTypeId").getCode()).isEqualTo("company-closure.error.vacationType.blackout");
        assertThat(errors.getFieldError("vacationTypeId").getArguments()).containsExactly("Inventur");
        assertThat(errors.getErrorCount()).isOne();
    }

    @Test
    void rejectsTypeListedByCompanyWideBlackout() {
        final VacationType<?> type = givenType(42L, HOLIDAY);
        final BlackoutPeriod blackout = blackout("Inventur", LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2026, DECEMBER, 27), true);
        blackout.setVacationTypes(List.of(type));
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(blackout));

        assertThat(validateNew(christmasForm(42L)).getFieldError("vacationTypeId")).isNotNull();
    }

    @Test
    void acceptsBlackoutLimitedToOtherTypes() {
        givenType(42L, HOLIDAY);
        final VacationType<?> other = ProvidedVacationType.builder(new StaticMessageSource()).id(7L).category(HOLIDAY).build();
        final BlackoutPeriod blackout = blackout("Inventur", LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2026, DECEMBER, 27), true);
        blackout.setVacationTypes(List.of(other));
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(blackout));

        assertThat(validateNew(christmasForm(42L)).hasErrors()).isFalse();
    }

    @Test
    void acceptsBlackoutLimitedToDepartments() {
        givenType(42L, HOLIDAY);
        final BlackoutPeriod blackout = blackout("Inventur", LocalDate.of(2026, DECEMBER, 27), LocalDate.of(2026, DECEMBER, 27), false);
        blackout.setAllVacationTypes(true);
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(blackout));

        assertThat(validateNew(christmasForm(42L)).hasErrors()).isFalse();
    }

    @Test
    void rejectsChangedTypeOfPlannedVersionInsideCompanyWideBlackoutAtTheVersion() {
        givenType(42L, HOLIDAY);
        coveringChristmasEve2027(true);
        final CompanyClosureFormDto form = unchangedPlannedTypedVersionForm(41L);
        form.getVersions().getFirst().setVacationTypeId(42L);

        final Errors errors = validateEditAsEntered(plannedTypedChristmasEve(41L), form);

        assertThat(errors.getFieldError("versions[0].vacationTypeId").getCode()).isEqualTo("company-closure.error.vacationType.blackout");
        assertThat(errors.getFieldError("vacationTypeId")).isNull();
    }

    @Test
    void untypedVersionGivenATypeInsideCompanyWideBlackoutGetsOnlyTheTypeError() {
        givenType(42L, HOLIDAY);
        coveringChristmasEve2027(true);
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, LocalDate.of(2027, JANUARY, 1)));
        final CompanyClosureEntry untyped = new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions);
        final CompanyClosureFormDto form = unchangedPlannedTypedVersionForm(42L);
        form.getVersions().getFirst().setDayLength(FULL);

        final Errors errors = validateEditAsEntered(untyped, form);

        assertThat(errors.getFieldError("versions[0].vacationTypeId").getCode()).isEqualTo("company-closure.error.vacationType.blackout");
        assertThat(errors.getErrorCount()).isOne();
    }

    @Test
    void acceptsUnchangedTypedDayInsideCompanyWideBlackout() {
        coveringChristmasEve2027(true);

        final Errors errors = validateEditAsEntered(plannedTypedChristmasEve(42L), unchangedPlannedTypedVersionForm(42L));

        assertThat(errors.getAllErrors()).isEmpty();
    }

    @Test
    void rejectsNewVersionWithTheValidFromOfAStartedTypedVersion() {
        final CompanyClosureFormDto form = new CompanyClosureFormDto();
        form.setNames(List.of(new CompanyClosureNameFormDto(GERMAN, "Heiligabend")));
        form.setPeriod(new CompanyClosurePeriodFormDto(CHRISTMAS_EVE));
        form.setDayLength(FULL);
        form.setValidFrom(LocalDate.of(2026, JANUARY, 1));

        final Errors errors = validateEditAsEntered(typedChristmasEveFrom(LocalDate.of(2026, JANUARY, 1)), form);

        assertThat(errors.getFieldError("validFrom").getCode()).isEqualTo("company-closure.error.validFrom.duplicate");
    }

    private void coveringChristmasEve2027(boolean allTypes) {
        final BlackoutPeriod blackout = blackout("Weihnachtssperre", LocalDate.of(2027, DECEMBER, 24), LocalDate.of(2027, DECEMBER, 24), true);
        blackout.setAllVacationTypes(allTypes);
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(blackout));
    }

    private static CompanyClosureEntry plannedTypedChristmasEve(Long typeId) {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1), typeId));
        return new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions);
    }

    /**
     * @return a form of {@link #plannedTypedChristmasEve} that enters no new version and keeps its planned version
     */
    private static CompanyClosureFormDto unchangedPlannedTypedVersionForm(Long typeId) {
        final CompanyClosureFormDto form = new CompanyClosureFormDto();
        form.setNames(List.of(new CompanyClosureNameFormDto(GERMAN, "Heiligabend")));
        form.setPeriod(new CompanyClosurePeriodFormDto(CHRISTMAS_EVE));
        form.setDayLength(ZERO);
        form.setVersions(List.of(new CompanyClosureVersionFormDto(new CompanyClosureVersion(CHRISTMAS_EVE, FULL, LocalDate.of(2027, JANUARY, 1), typeId))));
        return form;
    }

    private VacationType<?> givenType(Long id, org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory category) {
        final VacationType<?> type = ProvidedVacationType.builder(new StaticMessageSource()).id(id).category(category).build();
        when(vacationTypeService.getById(id)).thenReturn(Optional.of(type));
        return type;
    }

    private static CompanyClosureFormDto christmasForm(Long vacationTypeId) {
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(periodForm(MonthDay.of(DECEMBER, 27), MonthDay.of(DECEMBER, 27)));
        form.setVacationTypeId(vacationTypeId);
        return form;
    }

    private static CompanyClosureEntry typedChristmasEveFrom(LocalDate validFrom) {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, validFrom, 42L));
        return new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions);
    }

    private static CompanyClosureEntry christmasEveFullUntil(LocalDate zeroFrom) {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, FULL, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, ZERO, zeroFrom));
        return new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions);
    }

    private static CompanyClosureEntry christmasEve(DayLength dayLength) {
        return new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), List.of(new CompanyClosureVersion(CHRISTMAS_EVE, dayLength, null)));
    }

    private static CompanyClosureEntry newYearsEve() {
        final CompanyClosureVersion version = new CompanyClosureVersion(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 31)), NOON, null);
        return new CompanyClosureEntry(2L, locale -> "Silvester", Map.of(), List.of(version));
    }

    private static CompanyClosurePeriodFormDto periodForm(MonthDay start, MonthDay end) {
        return new CompanyClosurePeriodFormDto(new CompanyClosurePeriod(start, end));
    }

    /**
     * @return a form that only moves the version starting at {@code originalValidFrom}, without a new version
     */
    private static CompanyClosureFormDto formMovingVersion(LocalDate originalValidFrom, DayLength dayLength, LocalDate validFrom) {
        final CompanyClosureVersionFormDto version = new CompanyClosureVersionFormDto(new CompanyClosureVersion(CHRISTMAS_EVE, dayLength, originalValidFrom));
        version.setValidFrom(validFrom);
        final CompanyClosureFormDto form = validForm();
        form.setPeriod(new CompanyClosurePeriodFormDto(CHRISTMAS_EVE));
        form.setDayLength(FULL);
        form.setValidFrom(null);
        form.setVersions(List.of(version));
        return form;
    }

    private static CompanyClosureEntry christmasEveWithMorningFrom2028() {
        final List<CompanyClosureVersion> versions = List.of(
            new CompanyClosureVersion(CHRISTMAS_EVE, NOON, null),
            new CompanyClosureVersion(CHRISTMAS_EVE, MORNING, LocalDate.of(2028, JANUARY, 1)));
        return new CompanyClosureEntry(1L, locale -> "Heiligabend", Map.of(), versions);
    }

    /**
     * Validates the form with the period of the closure valid today, as the form starts with it.
     */
    private Errors validateEdit(CompanyClosureEntry entry, CompanyClosureFormDto form) {
        form.setPeriod(new CompanyClosurePeriodFormDto(entry.periodAt(LocalDate.of(2026, NOVEMBER, 6))));
        return validateEditAsEntered(entry, form);
    }

    private Errors validateEditAsEntered(CompanyClosureEntry entry, CompanyClosureFormDto form) {
        final Errors errors = new BeanPropertyBindingResult(form, "companyClosure");
        sut.validateEdit(entry, form, errors);
        return errors;
    }

    private void coveringBlackout() {
        when(blackoutPeriodService.getAllBlackoutPeriods()).thenReturn(List.of(
            blackout("Weihnachtssperre", LocalDate.of(2027, DECEMBER, 20), LocalDate.of(2027, DECEMBER, 31), true)));
    }

    private static BlackoutPeriod blackout(String title, LocalDate start, LocalDate end, boolean companyWide) {
        final BlackoutPeriod blackoutPeriod = new BlackoutPeriod();
        blackoutPeriod.setTitle(title);
        blackoutPeriod.setStartDate(start);
        blackoutPeriod.setEndDate(end);
        blackoutPeriod.setCompanyWide(companyWide);
        return blackoutPeriod;
    }

    private Errors validateEdit(MonthDay monthDay, CompanyClosureFormDto form) {
        return validateEdit(monthDay, ZERO, form);
    }

    private Errors validateEdit(MonthDay monthDay, DayLength existing, CompanyClosureFormDto form) {
        final CompanyClosureVersion version = new CompanyClosureVersion(CompanyClosurePeriod.of(monthDay), existing, null);
        return validateEdit(new CompanyClosureEntry(1L, locale -> "Alt", Map.of(), List.of(version)), form);
    }

    private static CompanyClosureFormDto validForm() {
        final CompanyClosureFormDto form = new CompanyClosureFormDto();
        form.setPeriod(periodForm(MonthDay.of(MAY, 15), MonthDay.of(MAY, 15)));
        form.setNames(List.of(new CompanyClosureNameFormDto(GERMAN, "Brückentag")));
        form.setDayLength(FULL);
        form.setValidFrom(LocalDate.of(2026, NOVEMBER, 6));
        return form;
    }

    private Errors validateNew(CompanyClosureFormDto form) {
        final Errors errors = new BeanPropertyBindingResult(form, "companyClosure");
        sut.validateNew(form, errors);
        return errors;
    }
}
