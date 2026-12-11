package org.synyx.urlaubsverwaltung.mail;


import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.simplejavamail.api.email.AttachmentResource;
import org.simplejavamail.api.email.Email;
import org.simplejavamail.converter.EmailConverter;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Properties;

import static jakarta.mail.Session.getInstance;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailSenderServiceTest {

    private MailSenderService sut;

    @Mock
    private JavaMailSender javaMailSender;

    @BeforeEach
    void setUp() {
        sut = new MailSenderService(javaMailSender, new MailProperties());
    }

    @Test
    void sendEmail() {
        final ArgumentCaptor<SimpleMailMessage> mailMessageArgumentCaptor = forClass(SimpleMailMessage.class);

        final String recipient = "hans@dampf.com";
        final String subject = "subject";
        final String body = "text";
        final String from = "from@example.org";
        final String replyTo = "replyTo@example.org";

        sut.sendEmail(from, replyTo, recipient, subject, body);

        verify(javaMailSender).send(mailMessageArgumentCaptor.capture());
        final SimpleMailMessage mailMessage = mailMessageArgumentCaptor.getValue();
        assertThat(mailMessage.getFrom()).contains(from);
        assertThat(mailMessage.getTo()).containsExactly(recipient);
        assertThat(mailMessage.getSubject()).isEqualTo(subject);
        assertThat(mailMessage.getText()).isEqualTo(body);
    }

    @Test
    void sendsNoMoreMailsPerMinuteThanConfigured() {
        final MailProperties mailProperties = new MailProperties();
        mailProperties.setMaxPerMinute(600);
        final MailSenderService limitedSut = new MailSenderService(javaMailSender, mailProperties);

        final long start = System.nanoTime();
        limitedSut.sendEmail("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text");
        limitedSut.sendEmail("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text");
        limitedSut.sendEmail("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text");
        final Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        verify(javaMailSender, times(3)).send(any(SimpleMailMessage.class));
        assertThat(elapsed).isGreaterThanOrEqualTo(Duration.ofMillis(200));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void doesNotSendMailForNullRecipients(final String recipient) {
        sut.sendEmail("from@example.org", "replyTo@example.org", recipient, "subject", "text");
        verifyNoInteractions(javaMailSender);
    }

    @Test
    void ensuresSendMailWithAttachment() throws Exception {
        final ArgumentCaptor<MimeMessage> mailMessageArgumentCaptor = forClass(MimeMessage.class);

        final String recipient = "hans@dampf.com";
        final String subject = "subject";
        final String body = "text";
        final String from = "from@example.org";
        final String replyTo = "replyTo@example.org";
        final List<MailAttachment> mailAttachments = List.of(new MailAttachment("name", new ByteArrayResource(new byte[]{})));

        final MimeMessage msg = new MimeMessage(getInstance(new Properties(), null));
        when(javaMailSender.createMimeMessage()).thenReturn(msg);

        sut.sendEmail(from, replyTo, recipient, subject, body, mailAttachments);

        verify(javaMailSender).send(mailMessageArgumentCaptor.capture());
        final MimeMessage mailMessage = mailMessageArgumentCaptor.getValue();
        assertThat(mailMessage.getFrom()).contains(new InternetAddress(from));
        assertThat(mailMessage.getAllRecipients()).containsExactly(new InternetAddress(recipient));
        assertThat(mailMessage.getSubject()).isEqualTo(subject);
        assertThat(readPlainContent(mailMessage)).hasToString(body);
    }

    @Test
    void ensuresRejectedMailWithAttachmentDoesNotThrowSoTheNextRecipientStillGetsIt() {
        when(javaMailSender.createMimeMessage()).thenReturn(new MimeMessage(getInstance(new Properties(), null)));
        doThrow(new MailSendException("550 mailbox unavailable")).when(javaMailSender).send(any(MimeMessage.class));

        final List<MailAttachment> mailAttachments = List.of(new MailAttachment("name", new ByteArrayResource(new byte[]{})));

        assertThatNoException().isThrownBy(() ->
            sut.sendEmail("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text", mailAttachments));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void doesNotSendMailWithAttachmentToNullRecipients(final String recipient) {
        sut.sendEmail("from@example.org", "replyTo@example.org", recipient, "subject", "text", List.of());
        verifyNoInteractions(javaMailSender);
    }

    @Test
    void sendsRowAsMimeMessage() throws Exception {
        when(javaMailSender.createMimeMessage()).thenReturn(new MimeMessage(getInstance(new Properties(), null)));

        sut.send(new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text", List.of(), Instant.now()));

        final ArgumentCaptor<MimeMessage> captor = forClass(MimeMessage.class);
        verify(javaMailSender).send(captor.capture());
        final MimeMessage message = captor.getValue();
        assertThat(message.getFrom()).containsExactly(new InternetAddress("from@example.org"));
        assertThat(message.getReplyTo()).containsExactly(new InternetAddress("replyTo@example.org"));
        assertThat(message.getAllRecipients()).containsExactly(new InternetAddress("hans@dampf.com"));
        assertThat(message.getSubject()).isEqualTo("subject");
        assertThat(readPlainContent(message)).isEqualTo("text");
    }

    @Test
    void sendsSubjectAndBodyWithUmlauts() throws Exception {
        when(javaMailSender.createMimeMessage()).thenReturn(new MimeMessage(getInstance(new Properties(), null)));
        final String sender = new InternetAddress("j@example.org", "Jürgen Müller", "UTF-8").toString();

        sut.send(new MailOutboxEntity(sender, "replyTo@example.org", "hans@dampf.com", "Überstunden für Jürgen", "Grüße\näöüß", List.of(), Instant.now()));

        final ArgumentCaptor<MimeMessage> captor = forClass(MimeMessage.class);
        verify(javaMailSender).send(captor.capture());
        final MimeMessage message = captor.getValue();
        assertThat(((InternetAddress) message.getFrom()[0]).getPersonal()).isEqualTo("Jürgen Müller");
        assertThat(message.getSubject()).isEqualTo("Überstunden für Jürgen");
        assertThat(readPlainContent(message)).isEqualTo("Grüße\näöüß");
    }

    @Test
    void sendsAttachmentsInOrder() throws Exception {
        when(javaMailSender.createMimeMessage()).thenReturn(new MimeMessage(getInstance(new Properties(), null)));
        final List<MailOutboxAttachment> attachments = List.of(
            new MailOutboxAttachment("b.csv", "B".getBytes(UTF_8)),
            new MailOutboxAttachment("a.ics", "A".getBytes(UTF_8))
        );

        sut.send(new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text", attachments, Instant.now()));

        final ArgumentCaptor<MimeMessage> captor = forClass(MimeMessage.class);
        verify(javaMailSender).send(captor.capture());
        final Email email = EmailConverter.mimeMessageToEmail(captor.getValue());
        assertThat(email.getPlainText()).isEqualTo("text");
        assertThat(email.getAttachments()).extracting(AttachmentResource::getName).containsExactly("b.csv", "a.ics");
        assertThat(email.getAttachments().getFirst().readAllBytes()).isEqualTo("B".getBytes(UTF_8));
    }

    @Test
    void throwsWhenSendingFails() {
        when(javaMailSender.createMimeMessage()).thenReturn(new MimeMessage(getInstance(new Properties(), null)));
        doThrow(new MailSendException("down")).when(javaMailSender).send(any(MimeMessage.class));
        final MailOutboxEntity row = new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text", List.of(), Instant.now());

        assertThatThrownBy(() -> sut.send(row)).isInstanceOf(MailSendException.class);
    }

    private String readPlainContent(MimeMessage message) {
        return EmailConverter.mimeMessageToEmail(message).getPlainText();
    }
}
