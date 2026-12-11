package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
class MailSenderService {

    private final JavaMailSender mailSender;

    @Autowired
    MailSenderService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    /**
     * Sends a mail of the outbox.
     *
     * @param mail the rendered mail to one recipient
     * @throws MailException if the mail cannot be built or the mail server does not accept it
     */
    void send(MailOutboxEntity mail) {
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
        mailSender.send(mimeMessage);
    }
}
