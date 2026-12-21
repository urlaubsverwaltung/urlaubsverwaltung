package org.synyx.urlaubsverwaltung.web;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class SlovenianDayMessagesTest {

    private static final Locale SLOVENIAN = Locale.forLanguageTag("sl");

    @ParameterizedTest
    @CsvSource({
        "0, 0",
        "1, 1",
        "2, 2",
        "3, 3",
        "4, 4",
        "5, 5",
        "5.5, '5,5'",
        "5.25, '5,25'",
        "101, 101",
        "102, 102",
        "103, 103",
        "111, 111"
    })
    void rendersDayCountsWithoutCountDependentNouns(double count, String formattedCount) {

        final ResourceBundleMessageSource messages = messageSource("messages");
        final ResourceBundleMessageSource mail = messageSource("MailMessages");
        final Object[] arguments = {count};

        assertThat(messages.getMessage("application.data.days", arguments, SLOVENIAN))
            .isEqualTo("Število dni: " + formattedCount);
        assertThat(messages.getMessage("sicknote.data.calendar.days", arguments, SLOVENIAN))
            .isEqualTo("Število koledarskih dni: " + formattedCount);
        assertThat(messages.getMessage("overview.vacations.holidayLeaveAllowed", arguments, SLOVENIAN))
            .isEqualTo("Število odobrenih dni: " + formattedCount);
        assertThat(messages.getMessage("applications.statistics.days.unit", arguments, SLOVENIAN))
            .isEqualTo("– število dni");
        assertThat(messages.getMessage("person.account.vacation.entitlement.remaining.notExpiring.two", arguments, SLOVENIAN))
            .isEqualTo(": " + formattedCount + ".");
        assertThat(mail.getMessage("days", arguments, SLOVENIAN))
            .isEqualTo("število dni: " + formattedCount);
    }

    @ParameterizedTest
    @CsvSource({"5.5, '5,5'", "101, 101", "102, 102"})
    void preservesOtherArgumentsInDayCountMessages(double count, String formattedCount) {

        final ResourceBundleMessageSource messages = messageSource("messages");
        final ResourceBundleMessageSource mail = messageSource("MailMessages");

        assertThat(messages.getMessage("overview.vacations.expired.description", new Object[]{2, count}, SLOVENIAN))
            .isEqualTo("Zapadlo: 2; skupno število dni preostalega dopusta: " + formattedCount + ".");
        assertThat(mail.getMessage("account.expired_remaining_vacation_days.management.line",
            new Object[]{count, "31.03.2026", 2}, SLOVENIAN))
            .isEqualTo("Število dni, ki so zapadli dne 31.03.2026: " + formattedCount + "; število dni preostalega dopusta: 2");
    }

    @ParameterizedTest
    @CsvSource({"0, danes", "1, jutri", "5.5, 'po naslednjem številu dni: 5,5'", "101, 'po naslednjem številu dni: 101'"})
    void preservesRelativeDatesInUpcomingLeaveMail(double count, String expected) {
        final ResourceBundleMessageSource mail = messageSource("MailMessages");
        assertThat(mail.getMessage("application.upcoming_application_to_applicant.starting_in", new Object[]{count}, SLOVENIAN))
            .isEqualTo("vaša odsotnost se začne " + expected);
    }

    @ParameterizedTest
    @CsvSource({"5", "101", "102", "103"})
    void rendersCountsWithoutCountDependentNouns(int count) {

        final ResourceBundleMessageSource messages = messageSource("messages");
        final ResourceBundleMessageSource mail = messageSource("MailMessages");
        final Object[] arguments = {count};

        assertThat(messages.getMessage("department-picker.persons", arguments, SLOVENIAN))
            .isEqualTo("Število oseb: " + count);
        assertThat(messages.getMessage("company.overview.distribution.sick-days.amountEmployees", arguments, SLOVENIAN))
            .isEqualTo("Število zaposlenih: " + count);
        assertThat(messages.getMessage("company.overview.distribution.sick-days.entry.single", arguments, SLOVENIAN))
            .isEqualTo("dni: " + count);
        assertThat(messages.getMessage("overtime.error.minimumReductionRequired", arguments, SLOVENIAN))
            .isEqualTo("Najmanjše koriščenje nadur v urah: " + count + ".");
        assertThat(mail.getMessage("subject.application.cronRemind", arguments, SLOVENIAN))
            .isEqualTo("Opomnik: število zahtevkov za odsotnost, ki čakajo na odobritev: " + count);
    }

    private static ResourceBundleMessageSource messageSource(String basename) {
        final ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename(basename);
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }
}
