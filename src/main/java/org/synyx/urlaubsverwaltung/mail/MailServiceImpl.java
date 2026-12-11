package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.internet.InternetAddress;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.MessageSource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.user.UserSettingsService;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import java.io.UnsupportedEncodingException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static java.lang.invoke.MethodHandles.lookup;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.slf4j.LoggerFactory.getLogger;

@Service
@EnableConfigurationProperties(MailProperties.class)
class MailServiceImpl implements MailService {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final MessageSource emailMessageSource;
    private final ITemplateEngine emailTemplateEngine;
    private final MailOutboxRepository mailOutboxRepository;
    private final MailProperties mailProperties;
    private final UserSettingsService userSettingsService;
    private final Clock clock;

    @Autowired
    MailServiceImpl(
        MessageSource emailMessageSource,
        ITemplateEngine emailTemplateEngine,
        MailOutboxRepository mailOutboxRepository,
        MailProperties mailProperties,
        UserSettingsService userSettingsService,
        Clock clock
    ) {
        this.emailMessageSource = emailMessageSource;
        this.emailTemplateEngine = emailTemplateEngine;
        this.mailOutboxRepository = mailOutboxRepository;
        this.mailProperties = mailProperties;
        this.userSettingsService = userSettingsService;
        this.clock = clock;
    }

    /**
     * Renders the mail for each recipient and stores it in the outbox, from where {@link MailOutboxSender} sends it.
     */
    @Async
    @Override
    public void send(final Mail mail) {

        final List<Person> recipients = getRecipients(mail);
        if (recipients.isEmpty()) {
            LOG.info("not sending e-mail because of empty recipients. subjectMessageKey={}", mail.getSubjectMessageKey());
        } else {
            final Map<Person, Locale> effectiveLocales = userSettingsService.getEffectiveLocale(recipients);
            final Instant createdAt = clock.instant();
            final List<MailOutboxEntity> outboxMails = recipients.stream()
                .map(recipient -> toOutboxMail(mail, recipient, effectiveLocales, createdAt))
                .flatMap(Optional::stream)
                .toList();
            mailOutboxRepository.saveAll(outboxMails);
        }
    }

    private Optional<MailOutboxEntity> toOutboxMail(Mail mail, Person recipient, Map<Person, Locale> effectiveLocales, Instant createdAt) {
        if (recipient.isEmailUnverified()) {
            LOG.debug("Not sending mail to person with id {}, because the email address is not verified.", recipient.getId());
            return Optional.empty();
        }

        final String email = recipient.getEmail();
        if (email == null || email.isBlank()) {
            LOG.debug("Could not send mail to E-Mail-Address of person with id {}, because email is empty.", recipient.getId());
            return Optional.empty();
        }

        final Locale effectiveLocale = effectiveLocales.get(recipient);

        final Context context = new Context(effectiveLocale);
        context.setVariables(mail.getTemplateModel(effectiveLocale));
        context.setVariable("baseLinkURL", getApplicationUrl());
        context.setVariable("rightPadder", RightPadder.getInstance());
        context.setVariable("recipient", recipient);

        final String from = generateMailAddressAndDisplayName(mailProperties.getFrom(), mailProperties.getFromDisplayName());

        final String replyToMailAddress = mail.getReplyTo().map(Person::getEmail).orElse(mailProperties.getReplyTo());
        final String replyToDisplayName = mail.getReplyTo().map(Person::getNiceName).orElse(mailProperties.getReplyToDisplayName());
        final String replyTo = generateMailAddressAndDisplayName(replyToMailAddress, replyToDisplayName);

        final String subject = getTranslation(effectiveLocale, mail.getSubjectMessageKey(), mail.getSubjectMessageArguments());
        final String body = emailTemplateEngine.process(mail.getTemplateName(), context);
        final List<MailOutboxAttachment> attachments = mail.getMailAttachments(effectiveLocale)
            .map(MailServiceImpl::toOutboxAttachments)
            .orElse(List.of());

        return Optional.of(new MailOutboxEntity(from, replyTo, email, subject, body, attachments, createdAt));
    }

    private static List<MailOutboxAttachment> toOutboxAttachments(List<MailAttachment> mailAttachments) {
        return mailAttachments.stream()
            .map(MailServiceImpl::toOutboxAttachment)
            .toList();
    }

    private static MailOutboxAttachment toOutboxAttachment(MailAttachment mailAttachment) {
        return new MailOutboxAttachment(mailAttachment.name(), mailAttachment.content().getByteArray());
    }

    private List<Person> getRecipients(Mail mail) {

        final List<Person> recipients = new ArrayList<>();
        mail.getMailAddressRecipients().ifPresent(recipients::addAll);

        // a deactivated person keeps the notifications set before, but takes no part any more
        return recipients.stream()
            .filter(Person::isActive)
            .distinct()
            .toList();
    }

    private String getTranslation(Locale locale, String key, Object... args) {
        return emailMessageSource.getMessage(key, args, locale);
    }

    private String getApplicationUrl() {
        final String applicationUrl = mailProperties.getApplicationUrl();
        return applicationUrl.endsWith("/") ? applicationUrl : applicationUrl + "/";
    }

    /**
     * Builds an address of the form {@code display name <address>}. The display name is quoted or encoded whenever
     * it contains characters that are not allowed in a header unencoded - a colon or a comma for instance, which can
     * appear both in the configured application name and in the name of a person.
     */
    private String generateMailAddressAndDisplayName(String address, String displayName) {
        try {
            return new InternetAddress(address, displayName, UTF_8.name()).toString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("expected UTF-8 to be supported", e);
        }
    }
}
