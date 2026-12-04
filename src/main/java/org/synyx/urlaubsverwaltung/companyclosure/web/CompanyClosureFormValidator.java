package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.validation.Errors;
import org.springframework.validation.Validator;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.blackoutperiod.BlackoutPeriod;
import org.synyx.urlaubsverwaltung.blackoutperiod.BlackoutPeriodService;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.Clock;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Comparator.nullsFirst;
import static org.springframework.util.StringUtils.hasText;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DateLimits.isTooFarInTheFuture;

@Component
class CompanyClosureFormValidator implements Validator {

    private static final String ERROR_MANDATORY_FIELD = "error.entry.mandatory";
    private static final String ERROR_NAMES_MANDATORY = "company-closure.error.names.mandatory";
    private static final String ERROR_VALID_FROM_PREVIOUS_YEAR = "company-closure.error.validFrom.previousYear";
    // the overlap check walks every day up to the latest "valid from"
    private static final String ERROR_TOO_FAR_IN_THE_FUTURE = "error.entry.tooFarInTheFuture";
    private static final String ERROR_DAY_RANGE = "company-closure.error.day.range";
    private static final String ERROR_MONTH_RANGE = "company-closure.error.month.range";
    private static final String ERROR_MONTH_DAY_INVALID = "company-closure.error.monthDay.invalid";
    private static final String ERROR_MONTH_DAY_LEAP_DAY = "company-closure.error.monthDay.leapDay";
    private static final String ERROR_PERIOD_OVERLAP = "company-closure.error.period.overlap";
    private static final String ERROR_PERIOD_START_TAKEN = "company-closure.error.period.start.taken";
    private static final String ERROR_DAY_LENGTH_MULTI_DAY = "company-closure.error.dayLength.multiDay";

    private static final String ERROR_VALID_FROM_DUPLICATE = "company-closure.error.validFrom.duplicate";
    private static final String ERROR_VERSION_NOT_EDITABLE = "company-closure.error.version.notEditable";

    private static final String ERROR_BLACKOUT_PERIOD = "company-closure.error.blackout-period";
    private static final String ERROR_VACATION_TYPE_STARTED = "company-closure.error.vacationType.started";
    private static final String ERROR_VACATION_TYPE_NOT_HOLIDAY = "company-closure.error.vacationType.notHoliday";
    private static final String ERROR_VACATION_TYPE_BLACKOUT = "company-closure.error.vacationType.blackout";

    private static final int MAX_DAY = 31;
    private static final int MAX_MONTH = 12;

    // errors that concern the whole period
    private static final String ATTRIBUTE_PERIOD = "period";
    private static final String ATTRIBUTE_PERIOD_START = "period.start";
    private static final String ATTRIBUTE_NAMES = "names";
    private static final String ATTRIBUTE_DAY_LENGTH = "dayLength";
    private static final String ATTRIBUTE_VALID_FROM = "validFrom";
    private static final String ATTRIBUTE_VACATION_TYPE_ID = "vacationTypeId";

    private final CompanyClosureService companyClosureService;
    private final BlackoutPeriodService blackoutPeriodService;
    private final VacationTypeService vacationTypeService;
    private final Clock clock;

    CompanyClosureFormValidator(CompanyClosureService companyClosureService, BlackoutPeriodService blackoutPeriodService,
                                VacationTypeService vacationTypeService, Clock clock) {
        this.companyClosureService = companyClosureService;
        this.blackoutPeriodService = blackoutPeriodService;
        this.vacationTypeService = vacationTypeService;
        this.clock = clock;
    }

    @Override
    public boolean supports(@NonNull Class<?> clazz) {
        return CompanyClosureFormDto.class.equals(clazz);
    }

    /**
     * Validates the fields of a new closure: names, period, day length and valid from.
     */
    @Override
    public void validate(@NonNull Object target, @NonNull Errors errors) {

        final CompanyClosureFormDto form = (CompanyClosureFormDto) target;

        validateNames(form, errors);
        validateVersion("", form.getPeriod(), form.getDayLength(), form.getVacationTypeId(), null, form.getValidFrom(), errors);
    }

    /**
     * Validates the fields of the new version or of a changed one.
     *
     * @param path                 prefix of the fields, e.g. '' or 'versions[0].'
     * @param storedVacationTypeId the type the version has so far, accepted even if no longer of category holiday
     */
    private void validateVersion(String path, CompanyClosurePeriodFormDto period, @Nullable DayLength dayLength,
                                 @Nullable Long vacationTypeId, @Nullable Long storedVacationTypeId,
                                 @Nullable LocalDate validFrom, Errors errors) {
        validatePeriod(path, period, dayLength, errors);
        if (vacationTypeId != null && !vacationTypeId.equals(storedVacationTypeId)
            && !errors.hasFieldErrors(path + ATTRIBUTE_VACATION_TYPE_ID) && !isHolidayType(vacationTypeId)) {
            errors.rejectValue(path + ATTRIBUTE_VACATION_TYPE_ID, ERROR_VACATION_TYPE_NOT_HOLIDAY);
        }
        if (dayLength == null) {
            errors.rejectValue(path + ATTRIBUTE_DAY_LENGTH, ERROR_MANDATORY_FIELD);
        }
        if (validFrom == null) {
            errors.rejectValue(path + ATTRIBUTE_VALID_FROM, ERROR_MANDATORY_FIELD);
        } else if (validFrom.isBefore(Year.now(clock).atDay(1))) {
            errors.rejectValue(path + ATTRIBUTE_VALID_FROM, ERROR_VALID_FROM_PREVIOUS_YEAR);
        } else if (isTooFarInTheFuture(validFrom, clock)) {
            errors.rejectValue(path + ATTRIBUTE_VALID_FROM, ERROR_TOO_FAR_IN_THE_FUTURE);
        }
    }

    private boolean isHolidayType(Long vacationTypeId) {
        return vacationTypeService.getById(vacationTypeId).filter(type -> type.isOfCategory(HOLIDAY)).isPresent();
    }

    private static void validateNames(CompanyClosureFormDto form, Errors errors) {
        final List<CompanyClosureNameFormDto> names = form.getNames();
        if (names == null || names.stream().noneMatch(name -> hasText(name.getName()))) {
            errors.rejectValue(ATTRIBUTE_NAMES, ERROR_NAMES_MANDATORY);
        }
    }

    /**
     * Validates start and end of a period and that a period of several days closes whole days only.
     *
     * @param path prefix of the fields, e.g. '' or 'versions[0].'
     */
    private static void validatePeriod(String path, CompanyClosurePeriodFormDto period, @Nullable DayLength dayLength, Errors errors) {
        final String periodPath = path + ATTRIBUTE_PERIOD;
        validateNumber(periodPath + ".startDay", period.getStartDay(), MAX_DAY, ERROR_DAY_RANGE, errors);
        validateNumber(periodPath + ".startMonth", period.getStartMonth(), MAX_MONTH, ERROR_MONTH_RANGE, errors);
        validateNumber(periodPath + ".endDay", period.getEndDay(), MAX_DAY, ERROR_DAY_RANGE, errors);
        validateNumber(periodPath + ".endMonth", period.getEndMonth(), MAX_MONTH, ERROR_MONTH_RANGE, errors);
        if (errors.hasFieldErrors(periodPath + ".*")) {
            return;
        }

        validateMonthDay(periodPath + ".start", period.getStart(), errors);
        validateMonthDay(periodPath + ".end", period.getEnd(), errors);
        if (errors.hasFieldErrors(periodPath + ".*")) {
            return;
        }

        if (dayLength != null && !period.toPeriod().allows(dayLength)) {
            errors.rejectValue(path + ATTRIBUTE_DAY_LENGTH, ERROR_DAY_LENGTH_MULTI_DAY);
        }
    }

    private static void validateMonthDay(String field, @Nullable MonthDay monthDay, Errors errors) {
        if (monthDay == null) {
            errors.rejectValue(field, ERROR_MONTH_DAY_INVALID);
        } else if (monthDay.equals(CompanyClosurePeriod.LEAP_DAY)) {
            errors.rejectValue(field, ERROR_MONTH_DAY_LEAP_DAY);
        }
    }

    /**
     * Validates that the number is given and between 1 and {@code max}. A field with an error already, i.e. an input
     * that is not a number, is left as it is: its value is {@code null} without being missing.
     */
    private static void validateNumber(String field, @Nullable Integer value, int max, String rangeError, Errors errors) {
        if (errors.hasFieldErrors(field)) {
            return;
        }
        if (value == null) {
            errors.rejectValue(field, ERROR_MANDATORY_FIELD);
        } else if (value < 1 || value > max) {
            errors.rejectValue(field, rangeError);
        }
    }

    /**
     * Validates a new closure: the fields of {@link #validate(Object, Errors)}, that it overlaps no other closure and
     * that it closes no day of a company-wide blackout period.
     */
    void validateNew(CompanyClosureFormDto form, Errors errors) {

        validateVersion("", form.getPeriod(), form.getDayLength(), form.getVacationTypeId(), null, form.getValidFrom(), errors);
        // the names do not change the resulting closure, so its checks run without them, e.g. for the impact
        if (!errors.hasErrors()) {
            final CompanyClosureEntry stored = new CompanyClosureEntry(null, locale -> "", Map.of(), List.of());
            final CompanyClosureEntry resulting = resultingEntry(form);
            validateNoOverlap(resulting, ATTRIBUTE_PERIOD, errors);
            validateStartNotTaken(form.getPeriod().getStart(), errors);
            validateNoCompanyWideBlackoutPeriod(stored, resulting, errors);
            validateVacationTypeNotBlocked(stored, resulting, ATTRIBUTE_VACATION_TYPE_ID, errors);
        }
        validateNames(form, errors);
    }

    /**
     * A closure stores the start it was created with as its day, which is unique. It stays when a version moves the
     * period, so a new closure must not start on the day another one was created with, even if it overlaps none.
     */
    private void validateStartNotTaken(MonthDay start, Errors errors) {
        companyClosureService.getCompanyClosureEntries().stream()
            .filter(other -> start.equals(other.legacyDay()))
            .findFirst()
            .ifPresent(other -> errors.rejectValue(ATTRIBUTE_PERIOD_START, ERROR_PERIOD_START_TAKEN, new Object[]{other.name(LocaleContextHolder.getLocale())}, null));
    }

    /**
     * @return the closure a valid form creates, without an id
     */
    CompanyClosureEntry resultingEntry(CompanyClosureFormDto form) {
        return new CompanyClosureEntry(null, locale -> "", Map.of(), List.of(form.toNewVersion()));
    }

    /**
     * @return the closure as it is after saving a valid form
     */
    CompanyClosureEntry resultingEntry(CompanyClosureEntry entry, CompanyClosureFormDto form) {
        final LocalDate today = LocalDate.now(clock);
        final boolean hasNewVersion = form.hasNewVersion(entry, today);
        return new CompanyClosureEntry(entry.id(), entry.nameByLocale(), entry.names(), resultingVersions(entry, form, hasNewVersion));
    }

    /**
     * Validates the changes of an existing closure: the names, the new version if one is entered, and the versions
     * starting in the current year or later, which may be changed. A version must not start at the same date as
     * another one, nor before the current year. The resulting closure must not overlap another one. Company-wide
     * blackout periods only block an edit that closes more of a day within them than is closed already.
     */
    void validateEdit(CompanyClosureEntry entry, CompanyClosureFormDto form, Errors errors) {
        final LocalDate today = LocalDate.now(clock);
        final LocalDate startOfYear = Year.now(clock).atDay(1);
        final boolean hasNewVersion = form.hasNewVersion(entry, today);

        validateNames(form, errors);
        if (hasNewVersion) {
            validateVersion("", form.getPeriod(), form.getDayLength(), form.getVacationTypeId(), null, form.getValidFrom(), errors);
        }

        final Set<LocalDate> editableValidFroms = new HashSet<>();
        for (CompanyClosureVersion version : entry.versions()) {
            if (isEditable(version.validFrom(), startOfYear)) {
                editableValidFroms.add(version.validFrom());
            }
        }

        final List<CompanyClosureVersionFormDto> versions = form.getVersions();
        for (int index = 0; index < versions.size(); index++) {
            validateEditableVersion(entry, versions.get(index), "versions[%d].".formatted(index), editableValidFroms, today, errors);
        }

        if (errors.hasErrors()) {
            return;
        }

        validateDistinctValidFroms(entry, form, hasNewVersion, errors);
        if (errors.hasErrors()) {
            return;
        }

        final CompanyClosureEntry resultingEntry = resultingEntry(entry, form);
        final String changedPath = changedVersionPath(entry, form, hasNewVersion);
        validateNoOverlap(resultingEntry, changedPath + ATTRIBUTE_PERIOD, errors);
        validateNoCompanyWideBlackoutPeriod(entry, resultingEntry, errors);
        validateVacationTypeNotBlocked(entry, resultingEntry, changedPath + ATTRIBUTE_VACATION_TYPE_ID, errors);
    }

    /**
     * @return whether a version with the given "valid from" may be changed: it starts in the current year or later
     */
    private static boolean isEditable(@Nullable LocalDate validFrom, LocalDate startOfYear) {
        return validFrom != null && !validFrom.isBefore(startOfYear);
    }

    private void validateEditableVersion(CompanyClosureEntry entry, CompanyClosureVersionFormDto version, String path,
                                         Set<LocalDate> editableValidFroms, LocalDate today, Errors errors) {
        // a version of the previous year after the turn of the year, or a manipulated form
        if (!editableValidFroms.contains(version.getOriginalValidFrom())) {
            errors.rejectValue(path + ATTRIBUTE_VALID_FROM, ERROR_VERSION_NOT_EDITABLE);
            return;
        }
        // applications are given for the days of a started version, they would stay without its type
        final Long typeId = version.getVacationTypeId();
        final Long storedTypeId = entry.vacationTypeIdAt(version.getOriginalValidFrom()).orElse(null);
        final boolean started = !version.getOriginalValidFrom().isAfter(today);
        if (started && storedTypeId != null && (typeId == null || (!typeId.equals(storedTypeId) && !isHolidayType(typeId)))) {
            errors.rejectValue(path + ATTRIBUTE_VACATION_TYPE_ID, ERROR_VACATION_TYPE_STARTED);
        }
        validateVersion(path, version.getPeriod(), version.getDayLength(), typeId, storedTypeId, version.getValidFrom(), errors);
    }

    /**
     * @return the stored versions with the changes of the form, as they are after saving: a version that is not part
     * of the form stays as it is. Includes the new version, sorted by "valid from" with the initial version first.
     */
    private static List<CompanyClosureVersion> resultingVersions(CompanyClosureEntry entry, CompanyClosureFormDto form, boolean hasNewVersion) {
        final Map<LocalDate, CompanyClosureVersion> changedByOldValidFrom = form.changesByOldValidFrom(entry);

        final List<CompanyClosureVersion> versions = new ArrayList<>();
        for (CompanyClosureVersion version : entry.versions()) {
            final CompanyClosureVersion changed = version.validFrom() == null ? null : changedByOldValidFrom.get(version.validFrom());
            versions.add(changed == null ? version : changed);
        }
        if (hasNewVersion) {
            versions.add(form.toNewVersion());
        }
        versions.sort(comparing(CompanyClosureVersion::validFrom, nullsFirst(naturalOrder())));
        return versions;
    }

    /**
     * The error is attached to the field that was entered: a version of the form, or the new version.
     */
    private static void validateDistinctValidFroms(CompanyClosureEntry entry, CompanyClosureFormDto form, boolean hasNewVersion, Errors errors) {
        final Set<LocalDate> submittedOriginals = new HashSet<>();
        for (CompanyClosureVersionFormDto version : form.getVersions()) {
            submittedOriginals.add(version.getOriginalValidFrom());
        }

        // the stored versions that are not part of the form keep their date
        final Set<LocalDate> seen = new HashSet<>();
        for (CompanyClosureVersion version : entry.versions()) {
            if (version.validFrom() != null && !submittedOriginals.contains(version.validFrom())) {
                seen.add(version.validFrom());
            }
        }

        final List<CompanyClosureVersionFormDto> versions = form.getVersions();
        for (int index = 0; index < versions.size(); index++) {
            if (!seen.add(versions.get(index).getValidFrom())) {
                errors.rejectValue("versions[%d].%s".formatted(index, ATTRIBUTE_VALID_FROM), ERROR_VALID_FROM_DUPLICATE);
            }
        }
        if (hasNewVersion && !seen.add(form.getValidFrom())) {
            errors.rejectValue(ATTRIBUTE_VALID_FROM, ERROR_VALID_FROM_DUPLICATE);
        }
    }

    /**
     * @return the path prefix of the fields an overlap or blocked type is shown at: the new version, otherwise the
     * first changed version. Only these changes can make the closure overlap another one.
     */
    private static String changedVersionPath(CompanyClosureEntry entry, CompanyClosureFormDto form, boolean hasNewVersion) {
        if (hasNewVersion) {
            return "";
        }
        final List<CompanyClosureVersionFormDto> versions = form.getVersions();
        for (int index = 0; index < versions.size(); index++) {
            final CompanyClosureVersionFormDto version = versions.get(index);
            if (entry.versionAt(version.getOriginalValidFrom()).filter(version::isChanged).isPresent()) {
                return "versions[%d].".formatted(index);
            }
        }
        return "";
    }

    /**
     * Two closures must not close the same day of the current year or later, earlier days are left as they are.
     */
    private void validateNoOverlap(CompanyClosureEntry resulting, String field, Errors errors) {
        final LocalDate startOfYear = Year.now(clock).atDay(1);
        companyClosureService.getCompanyClosureEntries().stream()
            .filter(other -> !other.id().equals(resulting.id()))
            .filter(other -> resulting.overlaps(other, startOfYear))
            .findFirst()
            .ifPresent(other -> errors.rejectValue(field, ERROR_PERIOD_OVERLAP, new Object[]{other.name(LocaleContextHolder.getLocale())}, null));
    }

    /**
     * A closure must not close more of a day within a company-wide blackout period than is closed already. Each day is
     * compared before and after the change, since a changed or moved version also changes the days the versions next
     * to it apply to, e.g. a later "valid from" extends the version before it. Removing a closure ({@code ZERO}) is
     * never blocked.
     */
    private void validateNoCompanyWideBlackoutPeriod(CompanyClosureEntry stored, CompanyClosureEntry resulting, Errors errors) {
        blackoutPeriodService.getAllBlackoutPeriods().stream()
            .filter(BlackoutPeriod::isCompanyWide)
            .sorted(comparing(BlackoutPeriod::getStartDate))
            .filter(period -> closesMoreIn(period, stored, resulting))
            .findFirst()
            .ifPresent(period -> errors.reject(ERROR_BLACKOUT_PERIOD, new Object[]{period.getTitle()}, null));
    }

    private static boolean closesMoreIn(BlackoutPeriod period, CompanyClosureEntry stored, CompanyClosureEntry resulting) {
        return new DateRange(period.getStartDate(), period.getEndDate()).stream()
            .anyMatch(date -> closesMoreAt(date, stored, resulting));
    }

    /**
     * Days given as vacation of a type are no closed days, the blackout check of the type covers them.
     */
    private static boolean closesMoreAt(LocalDate date, CompanyClosureEntry stored, CompanyClosureEntry resulting) {
        final DayLength before = stored.closedDayLengthOn(date);
        final DayLength after = resulting.closedDayLengthOn(date);
        return (after.covers(MORNING) && !before.covers(MORNING)) || (after.covers(NOON) && !before.covers(NOON));
    }

    /**
     * A day of the current or the next year that is given as vacation of a type must not be in a company-wide blackout
     * period that applies to the type. Days that are given with the type already are left as they are.
     */
    private void validateVacationTypeNotBlocked(CompanyClosureEntry stored, CompanyClosureEntry resulting, String field, Errors errors) {
        final LocalDate startOfYear = Year.now(clock).atDay(1);
        final List<BlackoutPeriod> companyWide = blackoutPeriodService.getAllBlackoutPeriods().stream()
            .filter(BlackoutPeriod::isCompanyWide)
            .sorted(comparing(BlackoutPeriod::getStartDate))
            .toList();
        if (companyWide.isEmpty()) {
            return;
        }
        startOfYear.datesUntil(startOfYear.plusYears(2))
            .filter(date -> resulting.vacationTypeIdOn(date).filter(type -> !Objects.equals(type, stored.vacationTypeIdOn(date).orElse(null))).isPresent())
            .flatMap(date -> companyWide.stream()
                .filter(period -> !date.isBefore(period.getStartDate()) && !date.isAfter(period.getEndDate()))
                .filter(period -> appliesToType(period, resulting.vacationTypeIdOn(date).orElseThrow()))
                .limit(1))
            .findFirst()
            .ifPresent(period -> errors.rejectValue(field, ERROR_VACATION_TYPE_BLACKOUT, new Object[]{period.getTitle()}, null));
    }

    private static boolean appliesToType(BlackoutPeriod period, Long vacationTypeId) {
        return period.appliesToAllVacationTypes()
            || period.getVacationTypes().stream().map(VacationType::getId).anyMatch(vacationTypeId::equals);
    }
}
