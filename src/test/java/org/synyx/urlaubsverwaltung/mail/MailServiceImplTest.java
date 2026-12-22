package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.user.UserSettingsService;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.time.ZoneOffset.UTC;
import static java.util.Arrays.asList;
import static java.util.Locale.ENGLISH;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.person.MailNotification.NOTIFICATION_EMAIL_APPLICATION_HOLIDAY_REPLACEMENT_UPCOMING;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@ExtendWith(MockitoExtension.class)
class MailServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private MailServiceImpl sut;

    @Mock
    private MessageSource messageSource;
    @Mock
    private ITemplateEngine emailTemplateEngine;
    @Mock
    private MailOutboxRepository mailOutboxRepository;
    @Mock
    private MailProperties mailProperties;
    @Mock
    private UserSettingsService userSettingsService;
    @Captor
    private ArgumentCaptor<List<MailOutboxEntity>> storedMailsCaptor;

    @BeforeEach
    void setUp() {
        when(messageSource.getMessage(any(), any(), any())).thenReturn("subject");
        when(emailTemplateEngine.process(any(String.class), any(Context.class))).thenReturn("emailBody");
        when(mailProperties.getFrom()).thenReturn("from@example.org");
        when(mailProperties.getFromDisplayName()).thenReturn("Urlaubsverwaltung");
        when(mailProperties.getReplyTo()).thenReturn("no-reply@example.org");
        when(mailProperties.getReplyToDisplayName()).thenReturn("Urlaubsverwaltung");
        when(mailProperties.getApplicationUrl()).thenReturn("http://localhost:8080");
        sut = new MailServiceImpl(messageSource, emailTemplateEngine, mailOutboxRepository, mailProperties, userSettingsService, Clock.fixed(NOW, UTC));
    }

    @Test
    void sendMailToWithPerson() {

        setupMockServletRequest();

        final Person hans = new Person();

        hans.setPermissions(List.of(USER));
        hans.setEmail("hans@example.org");

        final String subjectMessageKey = "subject.overtime.created";
        final String templateName = "overtime_office";

        final Mail mail = Mail.builder()
            .withRecipient(hans)
            .withSubject(subjectMessageKey)
            .withTemplate(templateName, _ -> new HashMap<>())
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailServiceImplTest::headersAndBody).containsExactly(tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "hans@example.org", "subject", "emailBody"));
    }

    @Test
    void sendMailToEachPerson() {

        setupMockServletRequest();

        final Person hans = new Person();

        hans.setPermissions(List.of(USER));
        hans.setEmail("hans@example.org");

        final Person franz = new Person();

        franz.setPermissions(List.of(USER));
        franz.setEmail("franz@example.org");
        final List<Person> persons = asList(hans, franz);

        final String subjectMessageKey = "subject.overtime.created";
        final String templateName = "overtime_office";

        final Mail mail = Mail.builder()
            .withRecipient(persons)
            .withSubject(subjectMessageKey)
            .withTemplate(templateName, _ -> new HashMap<>())
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailServiceImplTest::headersAndBody).containsExactlyInAnyOrder(
            tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "hans@example.org", "subject", "emailBody"),
            tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "franz@example.org", "subject", "emailBody")
        );
    }

    @Test
    void ensureNoMailIsSentToDeactivatedPerson() {

        setupMockServletRequest();

        final Person active = new Person();
        active.setEmail("active@example.org");
        active.setPermissions(List.of(USER));

        final Person deactivated = new Person();
        deactivated.setEmail("deactivated@example.org");
        deactivated.setPermissions(List.of());
        deactivated.setNotifications(List.of(NOTIFICATION_EMAIL_APPLICATION_HOLIDAY_REPLACEMENT_UPCOMING));

        final Mail mail = Mail.builder()
            .withRecipient(List.of(active, deactivated))
            .withSubject("subject.overtime.created")
            .withTemplate("overtime_office", _ -> new HashMap<>())
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailServiceImplTest::headersAndBody).containsExactly(tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "active@example.org", "subject", "emailBody"));
    }

    @Test
    void ensureNoMailIsSentToPersonWithUnverifiedEmail() {

        setupMockServletRequest();

        final Person verified = new Person();

        verified.setPermissions(List.of(USER));
        verified.setEmail("verified@example.org");
        verified.setEmailVerified(true);

        final Person unknown = new Person();

        unknown.setPermissions(List.of(USER));
        unknown.setEmail("unknown@example.org");

        final Person unverified = new Person();

        unverified.setPermissions(List.of(USER));
        unverified.setEmail("unverified@example.org");
        unverified.setEmailVerified(false);

        final Mail mail = Mail.builder()
            .withRecipient(List.of(verified, unknown, unverified))
            .withSubject("subject.overtime.created")
            .withTemplate("overtime_office", _ -> new HashMap<>())
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailServiceImplTest::headersAndBody).containsExactlyInAnyOrder(
            tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "verified@example.org", "subject", "emailBody"),
            tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "unknown@example.org", "subject", "emailBody")
        );
    }

    @Test
    void sendMailWithAttachment() {

        setupMockServletRequest();

        final Person hans = new Person();

        hans.setPermissions(List.of(USER));
        hans.setEmail("hans@example.org");

        final Person franz = new Person();

        franz.setPermissions(List.of(USER));
        franz.setEmail("franz@example.org");
        final List<Person> persons = asList(hans, franz);

        final String subjectMessageKey = "subject.overtime.created";
        final String templateName = "overtime_office";

        final ByteArrayResource iCal = new ByteArrayResource(new byte[]{}, "calendar.ics");

        final Mail mail = Mail.builder()
            .withRecipient(persons)
            .withSubject(subjectMessageKey)
            .withTemplate(templateName, _ -> new HashMap<>())
            .withAttachment("fileName", iCal)
            .build();

        sut.send(mail);

        final List<MailOutboxEntity> storedMails = storedMails();
        assertThat(storedMails).extracting(MailServiceImplTest::headersAndBody).containsExactlyInAnyOrder(
            tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "franz@example.org", "subject", "emailBody"),
            tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "hans@example.org", "subject", "emailBody")
        );
        assertThat(storedMails).allSatisfy(stored -> assertThat(stored.getAttachments()).extracting(MailOutboxAttachment::name).containsExactly("fileName"));
    }

    @Test
    void sendMailWithAttachmentToEachPerson() {

        setupMockServletRequest();

        final Person hans = new Person();

        hans.setPermissions(List.of(USER));
        hans.setEmail("hans@example.org");

        final Person franz = new Person();

        franz.setPermissions(List.of(USER));
        franz.setEmail("franz@example.org");
        final List<Person> persons = asList(hans, franz);

        final String subjectMessageKey = "subject.overtime.created";
        final String templateName = "overtime_office";

        final ByteArrayResource iCal = new ByteArrayResource(new byte[]{}, "calendar.ics");

        final Mail mail = Mail.builder()
            .withRecipient(persons)
            .withSubject(subjectMessageKey)
            .withTemplate(templateName, _ -> new HashMap<>())
            .withAttachment("fileName", iCal)
            .build();

        sut.send(mail);

        final List<MailOutboxEntity> storedMails = storedMails();
        assertThat(storedMails).extracting(MailServiceImplTest::headersAndBody).containsExactlyInAnyOrder(
            tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "hans@example.org", "subject", "emailBody"),
            tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "franz@example.org", "subject", "emailBody")
        );
        assertThat(storedMails).allSatisfy(stored -> assertThat(stored.getAttachments()).extracting(MailOutboxAttachment::name).containsExactly("fileName"));
    }

    @Test
    void sendMailWithLocaleAwareAttachmentPerRecipientLocale() {

        setupMockServletRequest();

        final Person hans = new Person();

        hans.setPermissions(List.of(USER));
        hans.setId(1L);
        hans.setEmail("hans@example.org");

        final Person john = new Person();

        john.setPermissions(List.of(USER));
        john.setId(2L);
        john.setEmail("john@example.org");

        when(userSettingsService.getEffectiveLocale(List.of(hans, john))).thenReturn(Map.of(hans, GERMAN, john, ENGLISH));

        final ByteArrayResource csv = new ByteArrayResource(new byte[]{});

        final Mail mail = Mail.builder()
            .withRecipient(List.of(hans, john))
            .withSubject("subject.account.updatedRemainingDays")
            .withTemplate("account_cron_updated_accounts_turn_of_the_year", _ -> new HashMap<>())
            .withAttachment(locale -> new MailAttachment("file_" + locale.getLanguage() + ".csv", csv))
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailOutboxEntity::getRecipient, stored -> stored.getAttachments().getFirst().name())
            .containsExactlyInAnyOrder(tuple("hans@example.org", "file_de.csv"), tuple("john@example.org", "file_en.csv"));
    }

    @Test
    void ensureDistinctRecipientsForSendMail() {

        setupMockServletRequest();

        final Person franz = new Person();

        franz.setPermissions(List.of(USER));
        franz.setEmail("franz@example.org");

        final String subjectMessageKey = "subject.overtime.created";
        final String templateName = "overtime_office";

        final Mail mail = Mail.builder()
            .withRecipient(List.of(franz, franz))
            .withSubject(subjectMessageKey)
            .withTemplate(templateName, _ -> new HashMap<>())
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailServiceImplTest::headersAndBody).containsExactly(tuple("Urlaubsverwaltung <from@example.org>", "Urlaubsverwaltung <no-reply@example.org>", "franz@example.org", "subject", "emailBody"));
    }

    @Test
    void sendMailWithReplyTo() {
        setupMockServletRequest();

        final Person hans = new Person("hans", "Dampf", "Hans", "hans@example.org");

        hans.setPermissions(List.of(USER));

        final String subjectMessageKey = "subject.overtime.created";
        final String templateName = "overtime_office";

        final ByteArrayResource iCal = new ByteArrayResource(new byte[]{}, "calendar.ics");

        final Mail mail = Mail.builder()
            .withRecipient(List.of(hans))
            .withSubject(subjectMessageKey)
            .withTemplate(templateName, _ -> new HashMap<>())
            .withAttachment("fileName", iCal)
            .withReplyToFrom(hans)
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailServiceImplTest::headersAndBody).containsExactly(tuple("Urlaubsverwaltung <from@example.org>", "Hans Dampf <hans@example.org>", "hans@example.org", "subject", "emailBody"));
    }

    @Test
    void ensureDisplayNameWithSpecialCharacterIsQuotedSoThatTheAddressStaysParsable() {
        setupMockServletRequest();

        when(mailProperties.getFromDisplayName()).thenReturn("focus:absence");
        when(mailProperties.getReplyToDisplayName()).thenReturn("focus:absence");

        final Person hans = new Person("hans", "Dampf", "Hans", "hans@example.org");

        hans.setPermissions(List.of(USER));

        final Mail mail = Mail.builder()
            .withRecipient(hans)
            .withSubject("subject.overtime.created")
            .withTemplate("overtime_office", _ -> new HashMap<>())
            .build();

        sut.send(mail);

        final MailOutboxEntity stored = storedMails().getFirst();
        assertThat(stored.getSender()).isEqualTo("\"focus:absence\" <from@example.org>");
        assertThat(stored.getReplyTo()).isEqualTo("\"focus:absence\" <no-reply@example.org>");

        // the colon made jakarta.mail reject the unquoted address
        assertThatNoException().isThrownBy(() -> InternetAddress.parse(stored.getSender(), true));
        assertThatNoException().isThrownBy(() -> InternetAddress.parse(stored.getReplyTo(), true));
    }

    @Test
    void ensureDisplayNameWithNonAsciiCharacterIsEncoded() throws AddressException {
        setupMockServletRequest();

        when(mailProperties.getFromDisplayName()).thenReturn("Ürlaub");
        when(mailProperties.getReplyToDisplayName()).thenReturn("Ürlaub");

        final Person hans = new Person("hans", "Dampf", "Hans", "hans@example.org");

        hans.setPermissions(List.of(USER));

        final Mail mail = Mail.builder()
            .withRecipient(hans)
            .withSubject("subject.overtime.created")
            .withTemplate("overtime_office", _ -> new HashMap<>())
            .build();

        sut.send(mail);

        final String sender = storedMails().getFirst().getSender();

        // a header must not carry raw non-ascii bytes, it is encoded as a rfc 2047 encoded-word
        assertThat(sender).isEqualTo("=?UTF-8?Q?=C3=9Crlaub?= <from@example.org>");
        assertThat(InternetAddress.parse(sender, true)[0].getPersonal()).isEqualTo("Ürlaub");
    }

    @Test
    void ensureDisplayNameOfReplyToPersonIsQuotedSoThatTheAddressStaysParsable() {
        setupMockServletRequest();

        final Person hans = new Person("hans", "Dampf, Jr.", "Hans", "hans@example.org");

        hans.setPermissions(List.of(USER));

        final Mail mail = Mail.builder()
            .withRecipient(hans)
            .withSubject("subject.overtime.created")
            .withTemplate("overtime_office", _ -> new HashMap<>())
            .withReplyToFrom(hans)
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailServiceImplTest::headersAndBody).containsExactly(tuple("Urlaubsverwaltung <from@example.org>", "\"Hans Dampf, Jr.\" <hans@example.org>", "hans@example.org", "subject", "emailBody"));
    }

    @Test
    void storesOneRowPerRecipientInOneCall() {
        setupMockServletRequest();

        final Person hans = new Person();
        hans.setPermissions(List.of(USER));
        hans.setEmail("hans@example.org");
        final Person franz = new Person();
        franz.setPermissions(List.of(USER));
        franz.setEmail("franz@example.org");

        final Mail mail = Mail.builder()
            .withRecipient(List.of(hans, franz))
            .withSubject("subject.overtime.created")
            .withTemplate("overtime_office", _ -> new HashMap<>())
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailOutboxEntity::getRecipient, MailOutboxEntity::getCreatedAt, MailOutboxEntity::getSendAfter)
            .containsExactly(tuple("hans@example.org", NOW, NOW), tuple("franz@example.org", NOW, NOW));
    }

    @Test
    void storesNoMailForBlankAddress() {
        setupMockServletRequest();

        final Person blank = new Person();
        blank.setPermissions(List.of(USER));
        blank.setEmail(" ");
        final Person hans = new Person();
        hans.setPermissions(List.of(USER));
        hans.setEmail("hans@example.org");

        final Mail mail = Mail.builder()
            .withRecipient(List.of(blank, hans))
            .withSubject("subject.overtime.created")
            .withTemplate("overtime_office", _ -> new HashMap<>())
            .build();

        sut.send(mail);

        assertThat(storedMails()).extracting(MailOutboxEntity::getRecipient).containsExactly("hans@example.org");
    }

    @Test
    void storesAttachmentsAsBytes() {
        setupMockServletRequest();

        final Person hans = new Person();
        hans.setPermissions(List.of(USER));
        hans.setEmail("hans@example.org");

        final Mail mail = Mail.builder()
            .withRecipient(hans)
            .withSubject("subject.overtime.created")
            .withTemplate("overtime_office", _ -> new HashMap<>())
            .withAttachment("calendar.ics", new ByteArrayResource("BEGIN:VCALENDAR".getBytes(UTF_8)))
            .build();

        sut.send(mail);

        final MailOutboxAttachment attachment = storedMails().getFirst().getAttachments().getFirst();
        assertThat(attachment.name()).isEqualTo("calendar.ics");
        assertThat(attachment.content()).isEqualTo("BEGIN:VCALENDAR".getBytes(UTF_8));
    }

    private List<MailOutboxEntity> storedMails() {
        verify(mailOutboxRepository).saveAll(storedMailsCaptor.capture());
        return storedMailsCaptor.getValue();
    }

    private void setupMockServletRequest() {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private static Tuple headersAndBody(MailOutboxEntity mail) {
        return tuple(mail.getSender(), mail.getReplyTo(), mail.getRecipient(), mail.getSubject(), mail.getBody());
    }
}
