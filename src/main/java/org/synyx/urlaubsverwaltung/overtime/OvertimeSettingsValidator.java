package org.synyx.urlaubsverwaltung.overtime;

import org.springframework.validation.Errors;

public final class OvertimeSettingsValidator {

    private static final String ERROR_MANDATORY_FIELD = "error.entry.mandatory";
    private static final String ERROR_INVALID_ENTRY = "error.entry.invalid";

    private OvertimeSettingsValidator() {
        // private
    }

    public static void validateOvertimeSettings(OvertimeSettings overtimeSettings, Errors errors) {

        // checked also when overtime is off, applications for leave of the category overtime use it anyway
        final Integer minimumOvertimeReduction = overtimeSettings.getMinimumOvertimeReduction();
        if (minimumOvertimeReduction == null || minimumOvertimeReduction < 0) {
            errors.rejectValue("overtimeSettings.minimumOvertimeReduction", "settings.overtime.minimumOvertimeReduction.error");
        }

        if (!overtimeSettings.isOvertimeActive()) {
            return;
        }

        // the overtime transfer hides the limits, an error at them could not be shown
        if (!overtimeSettings.isOvertimeSyncActive()) {
            validateOvertimeLimit(overtimeSettings.getMaximumOvertime(), "overtimeSettings.maximumOvertime", errors);
            validateOvertimeLimit(overtimeSettings.getMinimumOvertime(), "overtimeSettings.minimumOvertime", errors);
        }
    }

    private static void validateOvertimeLimit(Integer limit, String field, Errors errors) {

        if (limit == null) {
            errors.rejectValue(field, ERROR_MANDATORY_FIELD);
            return;
        }

        if (limit < 0) {
            errors.rejectValue(field, ERROR_INVALID_ENTRY);
        }
    }
}
