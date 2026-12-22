package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.MessagingException;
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
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static jakarta.mail.Session.getInstance;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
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
        sut = new MailSenderService(javaMailSender);
    }

    @Test
    void sendsAllMailsInOneCall() throws Exception {
        givenMimeMessages();

        final MailSenderResult result = sut.send(List.of(mail("hans@dampf.com", "subject", "text"), mail("franz@dampf.com", "other", "body")));

        assertThat(result).isEqualTo(new MailSenderResult(Map.of(), false));
        final MimeMessage[] messages = sentMessages();
        assertThat(messages).hasSize(2);
        assertThat(messages[0].getFrom()).containsExactly(new InternetAddress("from@example.org"));
        assertThat(messages[0].getReplyTo()).containsExactly(new InternetAddress("replyTo@example.org"));
        assertThat(messages[0].getAllRecipients()).containsExactly(new InternetAddress("hans@dampf.com"));
        assertThat(messages[0].getSubject()).isEqualTo("subject");
        assertThat(readPlainContent(messages[0])).isEqualTo("text");
        assertThat(messages[1].getAllRecipients()).containsExactly(new InternetAddress("franz@dampf.com"));
    }

    @Test
    void sendsSubjectAndBodyWithUmlauts() throws Exception {
        givenMimeMessages();
        final String sender = new InternetAddress("j@example.org", "Jürgen Müller", "UTF-8").toString();

        sut.send(List.of(new MailOutboxEntity(sender, "replyTo@example.org", "hans@dampf.com", "Überstunden für Jürgen", "Grüße\näöüß", List.of(), Instant.now())));

        final MimeMessage message = sentMessages()[0];
        assertThat(((InternetAddress) message.getFrom()[0]).getPersonal()).isEqualTo("Jürgen Müller");
        assertThat(message.getSubject()).isEqualTo("Überstunden für Jürgen");
        assertThat(readPlainContent(message)).isEqualTo("Grüße\näöüß");
    }

    @Test
    void sendsAttachmentsInOrder() throws Exception {
        givenMimeMessages();
        final List<MailOutboxAttachment> attachments = List.of(
            new MailOutboxAttachment("b.csv", "B".getBytes(UTF_8)),
            new MailOutboxAttachment("a.ics", "A".getBytes(UTF_8))
        );

        sut.send(List.of(new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text", attachments, Instant.now())));

        final Email email = EmailConverter.mimeMessageToEmail(sentMessages()[0]);
        assertThat(email.getPlainText()).isEqualTo("text");
        assertThat(email.getAttachments()).extracting(AttachmentResource::getName).containsExactly("b.csv", "a.ics");
        assertThat(email.getAttachments().getFirst().readAllBytes()).isEqualTo("B".getBytes(UTF_8));
    }

    @Test
    void returnsTheMailsTheServerRejected() {
        givenMimeMessages();
        final MessagingException rejection = new MessagingException("550 mailbox unavailable");
        doAnswer(invocation -> {
            final MimeMessage rejected = invocation.getArgument(1);
            throw new MailSendException(Map.of(rejected, rejection));
        }).when(javaMailSender).send(any(MimeMessage[].class));
        final MailOutboxEntity accepted = mail("hans@dampf.com", "subject", "text");
        final MailOutboxEntity rejected = mail("gone@dampf.com", "subject", "text");

        final MailSenderResult result = sut.send(List.of(accepted, rejected));

        assertThat(result).isEqualTo(new MailSenderResult(Map.of(rejected, rejection), false));
    }

    @Test
    void returnsMailThatCannotBeBuiltAndSendsTheOthers() throws Exception {
        givenMimeMessages();
        final MailOutboxEntity broken = mail("hans@dampf.com, franz@dampf.com", "subject", "text");
        final MailOutboxEntity fine = mail("hans@dampf.com", "subject", "text");

        final MailSenderResult result = sut.send(List.of(broken, fine));

        assertThat(result.serverFailed()).isFalse();
        assertThat(result.failedMails()).containsOnlyKeys(broken);
        assertThat(result.failedMails().get(broken)).isInstanceOf(MailPreparationException.class);
        final MimeMessage[] messages = sentMessages();
        assertThat(messages).hasSize(1);
        assertThat(messages[0].getAllRecipients()).containsExactly(new InternetAddress("hans@dampf.com"));
    }

    @Test
    void returnsTheUnsentMailsAndServerFailureWhenTheConnectionFails() {
        givenMimeMessages();
        final MessagingException refused = new MessagingException("connection refused");
        doAnswer(invocation -> {
            final MimeMessage unsent = invocation.getArgument(1);
            throw new MailSendException("Mail server connection failed", refused, Map.of(unsent, refused));
        }).when(javaMailSender).send(any(MimeMessage[].class));
        final MailOutboxEntity sent = mail("hans@dampf.com", "subject", "text");
        final MailOutboxEntity unsent = mail("franz@dampf.com", "subject", "text");

        final MailSenderResult result = sut.send(List.of(sent, unsent));

        assertThat(result).isEqualTo(new MailSenderResult(Map.of(unsent, refused), true));
    }

    @Test
    void returnsServerFailureWhenTheServerStopsAnswering() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread.startVirtualThread(() -> answerAndFallSilent(server, "220 ready", "250 hello"));
            final MailOutboxEntity mail = mail("hans@dampf.com", "subject", "text");

            final MailSenderResult result = new MailSenderService(mailSenderFor(server)).send(List.of(mail));

            assertThat(result.serverFailed()).isTrue();
            assertThat(result.failedMails()).containsOnlyKeys(mail);
            assertThat(result.failedMails().get(mail)).hasRootCauseInstanceOf(SocketTimeoutException.class);
        }
    }

    @Test
    void returnsServerFailureWhenTheServerStopsReading() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread.startVirtualThread(() -> answerAndFallSilent(server, "220 ready", "250 hello", "250 sender ok", "250 recipient ok", "354 go ahead"));
            // more than fits into the buffers of the sockets
            final List<MailOutboxAttachment> attachments = List.of(new MailOutboxAttachment("big.csv", new byte[20_000_000]));
            final MailOutboxEntity mail = new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text", attachments, Instant.now());

            final MailSenderResult result = new MailSenderService(mailSenderFor(server)).send(List.of(mail));

            assertThat(result.serverFailed()).isTrue();
            assertThat(result.failedMails()).containsOnlyKeys(mail);
            assertThat(result.failedMails().get(mail)).hasRootCauseInstanceOf(SocketException.class);
        }
    }

    @Test
    void treatsAllMailsAsSentWhenOnlyClosingTheConnectionFails() {
        givenMimeMessages();
        doThrow(new MailSendException("Failed to close server connection after message sending", new MessagingException("closed")))
            .when(javaMailSender).send(any(MimeMessage[].class));

        final MailSenderResult result = sut.send(List.of(mail("hans@dampf.com", "subject", "text")));

        assertThat(result).isEqualTo(new MailSenderResult(Map.of(), false));
    }

    @Test
    void throwsWhenTheLoginFails() {
        givenMimeMessages();
        doThrow(new MailAuthenticationException("login failed")).when(javaMailSender).send(any(MimeMessage[].class));
        final List<MailOutboxEntity> mails = List.of(mail("hans@dampf.com", "subject", "text"));

        assertThatThrownBy(() -> sut.send(mails)).isInstanceOf(MailAuthenticationException.class);
    }

    @Test
    void sendsNothingWithoutMails() {
        final MailSenderResult result = sut.send(List.of());

        assertThat(result).isEqualTo(new MailSenderResult(Map.of(), false));
        verifyNoInteractions(javaMailSender);
    }

    private static JavaMailSender mailSenderFor(ServerSocket server) {
        final JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost(server.getInetAddress().getHostAddress());
        mailSender.setPort(server.getLocalPort());
        mailSender.getJavaMailProperties().setProperty("mail.smtp.timeout", "500");
        mailSender.getJavaMailProperties().setProperty("mail.smtp.writetimeout", "500");
        return mailSender;
    }

    private static void answerAndFallSilent(ServerSocket server, String greeting, String... answers) {
        try (Socket socket = server.accept()) {
            final OutputStream out = socket.getOutputStream();
            final BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), US_ASCII));
            out.write((greeting + "\r\n").getBytes(US_ASCII));
            for (String answer : answers) {
                in.readLine();
                out.write((answer + "\r\n").getBytes(US_ASCII));
            }
            // keeps the connection open without reading until the test closes the server
            server.accept();
        } catch (IOException _) {
            // the test is over
        }
    }

    private void givenMimeMessages() {
        when(javaMailSender.createMimeMessage()).thenAnswer(_ -> new MimeMessage(getInstance(new Properties(), null)));
    }

    private MimeMessage[] sentMessages() {
        final ArgumentCaptor<MimeMessage[]> captor = ArgumentCaptor.forClass(MimeMessage[].class);
        verify(javaMailSender).send(captor.capture());
        return captor.getValue();
    }

    private static MailOutboxEntity mail(String recipient, String subject, String body) {
        return new MailOutboxEntity("from@example.org", "replyTo@example.org", recipient, subject, body, List.of(), Instant.now());
    }

    private static String readPlainContent(MimeMessage message) {
        return EmailConverter.mimeMessageToEmail(message).getPlainText();
    }
}
