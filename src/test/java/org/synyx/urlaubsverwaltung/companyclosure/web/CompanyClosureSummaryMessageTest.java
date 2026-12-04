package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.Locale;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

class CompanyClosureSummaryMessageTest {

    private final ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();

    CompanyClosureSummaryMessageTest() {
        messageSource.setBasename("messages");
        messageSource.setFallbackToSystemLocale(false);
        messageSource.setDefaultEncoding(UTF_8.name());
    }

    @Test
    void summaryInGermanUsesSingularAndPlural() {
        assertThat(messageSource.getMessage("company-closure.summary", new Object[]{"2026", 0}, Locale.GERMAN))
            .isEqualTo("Betriebsurlaub 2026: für 0 Personen angelegt");
        assertThat(messageSource.getMessage("company-closure.summary", new Object[]{"2026", 1}, Locale.GERMAN))
            .isEqualTo("Betriebsurlaub 2026: für 1 Person angelegt");
        assertThat(messageSource.getMessage("company-closure.summary", new Object[]{"2026", 2}, Locale.GERMAN))
            .isEqualTo("Betriebsurlaub 2026: für 2 Personen angelegt");
    }

    @Test
    void summaryInEnglishUsesSingularAndPlural() {
        assertThat(messageSource.getMessage("company-closure.summary", new Object[]{"2026", 0}, Locale.ENGLISH))
            .isEqualTo("Company vacation 2026: created for 0 persons");
        assertThat(messageSource.getMessage("company-closure.summary", new Object[]{"2026", 1}, Locale.ENGLISH))
            .isEqualTo("Company vacation 2026: created for 1 person");
        assertThat(messageSource.getMessage("company-closure.summary", new Object[]{"2026", 2}, Locale.ENGLISH))
            .isEqualTo("Company vacation 2026: created for 2 persons");
    }
}
