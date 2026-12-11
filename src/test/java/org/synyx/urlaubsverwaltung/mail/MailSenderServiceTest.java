package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.simplejavamail.api.email.AttachmentResource;
import org.simplejavamail.api.email.Email;
import org.simplejavamail.converter.EmailConverter;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Instant;
import java.util.List;
import java.util.Properties;

import static jakarta.mail.Session.getInstance;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailSenderServiceTest {

    private MailSenderService sut;

    @Mock
    private JavaMailSender javaMailSender;

    @BeforeEach
    void setUp() {
        sut = new MailSenderService(javaMailSender);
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
