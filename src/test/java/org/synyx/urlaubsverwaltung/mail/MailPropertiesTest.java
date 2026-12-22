package org.synyx.urlaubsverwaltung.mail;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MailPropertiesTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @Test
    void sendsHundredMailsPerIntervalByDefault() {
        final MailProperties mailProperties = validMailProperties();

        assertThat(mailProperties.getMaxPerMinute()).isEqualTo(600);
        assertThat(mailProperties.getSendInterval()).isEqualTo(Duration.ofSeconds(10));
        assertThat(mailProperties.getMailsPerSendInterval()).isEqualTo(100);
        assertThat(validator.validate(mailProperties)).isEmpty();
    }

    @Test
    void sharesTheRateOverShortIntervals() {
        final MailProperties mailProperties = validMailProperties();
        mailProperties.setMaxPerMinute(60000);
        mailProperties.setSendInterval(Duration.ofMillis(100));

        assertThat(mailProperties.getMailsPerSendInterval()).isEqualTo(100);
    }

    @Test
    void sendsNoMoreThanTheRateOfOneMinutePerRunForLongIntervals() {
        final MailProperties mailProperties = validMailProperties();
        mailProperties.setMaxPerMinute(60);
        mailProperties.setSendInterval(Duration.ofMinutes(5));

        assertThat(mailProperties.getMailsPerSendInterval()).isEqualTo(60);
        assertThat(validator.validate(mailProperties)).isEmpty();
    }

    @Test
    void rejectsRateBelowOneMailPerInterval() {
        final MailProperties mailProperties = validMailProperties();
        mailProperties.setMaxPerMinute(5);

        assertThat(mailProperties.getMailsPerSendInterval()).isZero();
        final Set<ConstraintViolation<MailProperties>> violations = validator.validate(mailProperties);
        assertThat(violations).extracting(violation -> violation.getPropertyPath().toString())
            .containsExactly("atLeastOneMailPerSendInterval");
    }

    @Test
    void acceptsOneMailPerInterval() {
        final MailProperties mailProperties = validMailProperties();
        mailProperties.setMaxPerMinute(6);

        assertThat(mailProperties.getMailsPerSendInterval()).isEqualTo(1);
        assertThat(validator.validate(mailProperties)).isEmpty();
    }

    private static MailProperties validMailProperties() {
        final MailProperties mailProperties = new MailProperties();
        mailProperties.setFrom("from@example.org");
        mailProperties.setFromDisplayName("Urlaubsverwaltung");
        mailProperties.setReplyTo("reply@example.org");
        mailProperties.setReplyToDisplayName("Urlaubsverwaltung");
        mailProperties.setApplicationUrl("https://example.org");
        return mailProperties;
    }
}
