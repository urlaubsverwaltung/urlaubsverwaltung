package org.synyx.urlaubsverwaltung.overtime;

import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.validation.Errors;
import org.springframework.validation.Validator;
import org.synyx.urlaubsverwaltung.settings.SettingsService;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;

import static org.synyx.urlaubsverwaltung.period.DateLimits.isTooFarInTheFuture;
import static org.synyx.urlaubsverwaltung.period.DateLimits.isTooFarInThePast;

/**
 * Validates overtime record.
 */
@Component
public class OvertimeFormValidator implements Validator {

    private static final String ERROR_MANDATORY = "error.entry.mandatory";
    private static final String ERROR_INVALID_PERIOD = "error.entry.invalidPeriod";
    private static final String ERROR_TOO_FAR_IN_THE_PAST = "error.entry.tooFarInThePast";
    private static final String ERROR_TOO_FAR_IN_THE_FUTURE = "error.entry.tooFarInTheFuture";
    private static final String ERROR_MAX_OVERTIME = "overtime.data.numberOfHours.error.maxOvertime";
    private static final String ERROR_MIN_OVERTIME = "overtime.data.numberOfHours.error.minOvertime";
    private static final String ERROR_OVERTIME_DEACTIVATED = "overtime.record.error.deactivated";

    private static final String ATTRIBUTE_START_DATE = "startDate";
    private static final String ATTRIBUTE_END_DATE = "endDate";

    private final OvertimeService overtimeService;
    private final SettingsService settingsService;
    private final Clock clock;

    @Autowired
    OvertimeFormValidator(OvertimeService overtimeService, SettingsService settingsService, Clock clock) {
        this.overtimeService = overtimeService;
        this.settingsService = settingsService;
        this.clock = clock;
    }

    @Override
    public boolean supports(@NonNull Class<?> clazz) {
        return OvertimeFormDto.class.equals(clazz);
    }

    @Override
    public void validate(@NonNull Object target, @NonNull Errors errors) {

        final OvertimeFormDto overtimeFormDto = (OvertimeFormDto) target;
        final OvertimeSettings overtimeSettings = settingsService.getSettings().getOvertimeSettings();

        if (!overtimeSettings.isOvertimeActive()) {
            errors.reject(ERROR_OVERTIME_DEACTIVATED);

            // if overtime management is deactivated, no need to execute further validation
            return;
        }

        validatePeriod(overtimeFormDto, errors);
        validateNumberOfHours(overtimeSettings, overtimeFormDto, errors);

        // the overtime transfer takes any balance from the time tracking, so records of the office are not limited either
        if (!overtimeSettings.isOvertimeSyncActive()) {
            validateMaximumOvertimeNotReached(overtimeSettings, overtimeFormDto, errors);
        }
    }

    private void validatePeriod(OvertimeFormDto overtimeFormDto, Errors errors) {

        final LocalDate startDate = overtimeFormDto.getStartDate();
        final LocalDate endDate = overtimeFormDto.getEndDate();

        validateDateNotNull(startDate, ATTRIBUTE_START_DATE, errors);
        validateDateNotNull(endDate, ATTRIBUTE_END_DATE, errors);

        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            errors.rejectValue(ATTRIBUTE_END_DATE, ERROR_INVALID_PERIOD);
        }

        if (startDate != null && isTooFarInThePast(startDate, clock)) {
            errors.rejectValue(ATTRIBUTE_START_DATE, ERROR_TOO_FAR_IN_THE_PAST);
        }

        if (endDate != null && isTooFarInTheFuture(endDate, clock)) {
            errors.rejectValue(ATTRIBUTE_END_DATE, ERROR_TOO_FAR_IN_THE_FUTURE);
        }
    }

    private void validateDateNotNull(LocalDate date, String field, Errors errors) {
        // may be that date field is null because of cast exception, than there is already a field error
        if (date == null && !errors.hasFieldErrors(field)) {
            errors.rejectValue(field, ERROR_MANDATORY);
        }
    }

    private void validateNumberOfHours(OvertimeSettings overtimeSettings, OvertimeFormDto overtimeFormDto, Errors errors) {

        final BigDecimal hours = overtimeFormDto.getHours();
        final Integer minutes = overtimeFormDto.getMinutes();

        final boolean overtimeReductionEnabled = overtimeSettings.isOvertimeReductionWithoutApplicationPossible();

        if (hours == null && minutes == null) {
            errors.rejectValue("hours", "overtime.error.hoursOrMinutesRequired");
            errors.rejectValue("minutes", "overtime.error.hoursOrMinutesRequired");
        } else if (!overtimeReductionEnabled && (overtimeFormDto.isReduce() || (hours != null && hours.signum() < 0) || (minutes != null && minutes < 0))) {
            errors.rejectValue("reduce", "overtime.error.overtimeReductionNotAllowed");
        }
    }

    private void validateMaximumOvertimeNotReached(OvertimeSettings overtimeSettings, OvertimeFormDto overtimeFormDto, Errors errors) {

        final Duration numberOfHours = overtimeFormDto.getDuration();
        if (numberOfHours != null) {
            final Duration maximumOvertime = Duration.ofHours(overtimeSettings.getMaximumOvertime());
            final Duration minimumOvertime = Duration.ofHours(overtimeSettings.getMinimumOvertime());

            if (maximumOvertime.isZero()) {
                errors.reject(ERROR_OVERTIME_DEACTIVATED);
                return;
            }

            final Duration currentOvertime = overtimeService.getLeftOvertimeForPerson(overtimeFormDto.getPerson());
            Duration leftOvertime = currentOvertime;

            final Long overtimeRecordId = overtimeFormDto.getId();
            if (overtimeRecordId != null) {
                final Optional<Overtime> overtimeRecordOptional = overtimeService.getOvertimeById(new OvertimeId(overtimeRecordId));
                if (overtimeRecordOptional.isPresent()) {
                    leftOvertime = leftOvertime.minus(overtimeRecordOptional.get().duration());
                }
            }

            final BigInteger leftOvertimeInSeconds = BigInteger.valueOf(leftOvertime.getSeconds());
            final BigInteger numberOfHoursInSeconds = BigInteger.valueOf(numberOfHours.getSeconds());
            final BigInteger totalSeconds = leftOvertimeInSeconds.add(numberOfHoursInSeconds);
            // a balance outside the limits may still move towards them, e.g. reducing overtime above the maximum
            final BigInteger currentSeconds = BigInteger.valueOf(currentOvertime.getSeconds());

            // left overtime + overtime record must not be greater than maximum overtime
            final BigInteger maxSeconds = BigInteger.valueOf(maximumOvertime.getSeconds());
            if (totalSeconds.compareTo(maxSeconds) > 0 && totalSeconds.compareTo(currentSeconds) > 0) {
                // maxOvertime is an Integer -> save to extract hours here
                errors.reject(ERROR_MAX_OVERTIME, new Object[]{maximumOvertime.toHours()}, null);
            }

            // left overtime + overtime record must be greater than minimum overtime
            // are missing hours (means negative)
            final BigInteger minNegatedSeconds = BigInteger.valueOf(minimumOvertime.negated().getSeconds());
            if (totalSeconds.compareTo(minNegatedSeconds) < 0 && totalSeconds.compareTo(currentSeconds) < 0) {
                // minimumOvertime is an Integer -> save to extract hours here
                errors.reject(ERROR_MIN_OVERTIME, new Object[]{minimumOvertime.toHours()}, null);
            }
        }
    }
}
