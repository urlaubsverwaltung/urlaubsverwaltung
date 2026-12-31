package org.synyx.urlaubsverwaltung.util;

import org.springframework.context.MessageSource;

import java.time.Duration;
import java.util.Locale;

public final class DurationFormatter {

    public static String toDurationString(Duration javaTimeDuration, MessageSource messageSource, Locale locale) {
        return format(javaTimeDuration, messageSource, locale, true);
    }

    public static String toDurationStringWithFullUnits(Duration duration, MessageSource messageSource, Locale locale) {
        return format(duration, messageSource, locale, false);
    }

    private static String format(Duration javaTimeDuration, MessageSource messageSource, Locale locale, boolean abbreviate) {
        if (javaTimeDuration == null) {
            return "";
        }

        final boolean negative = javaTimeDuration.isNegative();
        final long hours = javaTimeDuration.abs().toHours();
        final int minutes = javaTimeDuration.abs().toMinutesPart();

        String value = "";

        if (hours > 0) {
            final String unit = abbreviate
                ? messageSource.getMessage("hours.abbr", new Object[]{}, locale)
                : messageSource.getMessage("duration.hours.unit", new Object[]{hours}, locale);
            value += hours + " " + unit;
        }

        if (minutes > 0) {
            if (hours > 0) {
                value += " ";
            }
            final String unit = abbreviate
                ? messageSource.getMessage("minutes.abbr", new Object[]{}, locale)
                : messageSource.getMessage("duration.minutes.unit", new Object[]{minutes}, locale);
            value += minutes + " " + unit;
        }

        if (hours == 0 && minutes == 0) {
            value = messageSource.getMessage("overtime.person.zero", new Object[]{}, locale);
        }

        return negative ? "-" + value : value;
    }

    private DurationFormatter() {
        // ok
    }
}
