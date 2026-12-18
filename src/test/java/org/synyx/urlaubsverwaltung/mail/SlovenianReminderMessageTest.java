package org.synyx.urlaubsverwaltung.mail;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class SlovenianReminderMessageTest {

    @Test
    void identifiesTheSubmissionDateInTheReminder() {

        final ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("MailMessages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);

        final String reminder = messages.getMessage("application.remind.to_management",
            new Object[]{"Ana", "08.12.2026"}, Locale.forLanguageTag("sl"));

        assertThat(reminder).isEqualTo("oseba Ana vas prosi, da obravnavate zahtevek za odsotnost, oddan dne 08.12.2026.");
    }
}
