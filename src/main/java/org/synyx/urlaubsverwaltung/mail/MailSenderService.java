package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;

@Service
class MailSenderService {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final JavaMailSender mailSender;
    private final long sendIntervalNanos;
    private long nextSendSlotNanos = System.nanoTime();

    @Autowired
    MailSenderService(JavaMailSender mailSender, MailProperties mailProperties) {
        this.mailSender = mailSender;
        this.sendIntervalNanos = sendIntervalNanos(mailProperties.getMaxPerMinute());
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

    /**
     * Send a mail with the given subject and text to the given recipients.
     *
     * @param from      mail address from where the mail is sent
     * @param recipient mail address where the mail should be sent to
     * @param subject   mail subject
     * @param text      mail body
     */
    void sendEmail(String from, String replyTo, @Nullable String recipient, String subject, String text) {

        if (recipient == null || recipient.isBlank()) {
            LOG.warn("Could not send email to empty recipients!");
            return;
        }

        final SimpleMailMessage mailMessage = new SimpleMailMessage();
        mailMessage.setFrom(from);
        mailMessage.setReplyTo(replyTo);
        mailMessage.setTo(recipient);
        mailMessage.setSubject(subject);
        mailMessage.setText(text);

        try {
            awaitSendSlot();
            mailSender.send(mailMessage);

            if (LOG.isDebugEnabled()) {
                for (String recipient1 : mailMessage.getTo()) {
                    LOG.debug("Sent email to {}", recipient1);
                }
                LOG.debug("To={}\n\nSubject={}\n\nText={}",
                    Arrays.toString(mailMessage.getTo()), mailMessage.getSubject(), mailMessage.getText());
            }
        } catch (MailException ex) {
            for (String recipient1 : mailMessage.getTo()) {
                LOG.error("Sending email to {} failed", recipient1, ex);
            }
        }
    }

    /**
     * Send a mail with the given subject and text to the given recipients.
     *
     * @param from            mail address from where the mail is sent
     * @param recipient       mail address where the mail should be sent to
     * @param subject         mail subject
     * @param text            mail body
     * @param mailAttachments List of attachments to add to the mail
     */
    void sendEmail(String from, String replyTo, @Nullable String recipient, String subject, String text, List<MailAttachment> mailAttachments) {

        if (recipient == null || recipient.isBlank()) {
            LOG.warn("Could not send email to empty recipients!");
            return;
        }

        final MimeMessage mimeMessage = mailSender.createMimeMessage();
        try {
            final MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true);
            helper.setFrom(from);
            helper.setReplyTo(replyTo);
            helper.setTo(recipient);
            helper.setSubject(subject);
            helper.setText(text);

            for (MailAttachment mailAttachment : mailAttachments) {
                helper.addAttachment(mailAttachment.name(), mailAttachment.content());
            }

            awaitSendSlot();
            mailSender.send(mimeMessage);
        } catch (MessagingException | MailException e) {
            LOG.error("Sending email to {} failed", recipient, e);
        }
    }

    /**
     * Waits until the next mail may be sent according to {@code uv.mail.maxPerMinute}.
     */
    private void awaitSendSlot() {
        // shortcut: the limit holds per instance and waiting mails are lost on shutdown, use a persistent outbox when this matters
        final long waitNanos = reserveSendSlot();
        try {
            Thread.sleep(Duration.ofNanos(waitNanos));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized long reserveSendSlot() {
        final long now = System.nanoTime();
        final long slot = nextSendSlotNanos - now > 0 ? nextSendSlotNanos : now;
        nextSendSlotNanos = slot + sendIntervalNanos;
        return slot - now;
    }

    private static long sendIntervalNanos(@Nullable Integer maxPerMinute) {
        return maxPerMinute == null ? 0 : Duration.ofMinutes(1).dividedBy(maxPerMinute).toNanos();
    }
}
