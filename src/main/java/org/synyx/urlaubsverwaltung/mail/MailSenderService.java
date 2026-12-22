package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.springframework.core.NestedExceptionUtils.getMostSpecificCause;

@Service
class MailSenderService {

    private final JavaMailSender mailSender;

    @Autowired
    MailSenderService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    /**
     * Sends the mails of the outbox over one connection to the mail server.
     *
     * @param mails the rendered mails, one per recipient
     * @return the mails that could not be built or were not sent, and whether the mail server failed
     * @throws MailException if it is unknown which mails were sent, e.g. when the login failed after a lost connection
     */
    MailSenderResult send(List<MailOutboxEntity> mails) {
        final Map<MailOutboxEntity, Exception> failedMails = new HashMap<>();
        final Map<MimeMessage, MailOutboxEntity> mailsByMessage = new LinkedHashMap<>();
        for (MailOutboxEntity mail : mails) {
            try {
                mailsByMessage.put(toMimeMessage(mail), mail);
            } catch (MailPreparationException e) {
                failedMails.put(mail, e);
            }
        }

        if (mailsByMessage.isEmpty()) {
            return new MailSenderResult(failedMails, false);
        }

        try {
            mailSender.send(mailsByMessage.keySet().toArray(MimeMessage[]::new));
            return new MailSenderResult(failedMails, false);
        } catch (MailSendException e) {
            e.getFailedMessages().forEach((message, exception) -> failedMails.put(mailsByMessage.get(message), exception));
            // with a cause the connection failed, without one the server rejected single mails or the connection broke while sending
            final boolean connectionFailed = e.getCause() != null && !e.getFailedMessages().isEmpty();
            final boolean connectionBroke = e.getFailedMessages().values().stream().anyMatch(MailSenderService::isConnectionFailure);
            return new MailSenderResult(failedMails, connectionFailed || connectionBroke);
        }
    }

    private static boolean isConnectionFailure(Exception exception) {
        // not only a SocketTimeoutException: a write timeout closes the socket and ends in a SocketException
        return getMostSpecificCause(exception) instanceof IOException;
    }

    private MimeMessage toMimeMessage(MailOutboxEntity mail) {
        final List<MailOutboxAttachment> attachments = mail.getAttachments();
        final MimeMessage mimeMessage = mailSender.createMimeMessage();
        try {
            final MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, !attachments.isEmpty());
            helper.setFrom(mail.getSender());
            helper.setReplyTo(mail.getReplyTo());
            helper.setTo(mail.getRecipient());
            helper.setSubject(mail.getSubject());
            helper.setText(mail.getBody());
            for (MailOutboxAttachment attachment : attachments) {
                helper.addAttachment(attachment.name(), new ByteArrayResource(attachment.content()));
            }
        } catch (MessagingException e) {
            throw new MailPreparationException(e);
        }
        return mimeMessage;
    }
}
