package org.synyx.urlaubsverwaltung.mail;

import org.slf4j.Logger;
import org.springframework.data.domain.Limit;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;

/**
 * Sends the due mails of the outbox of the current tenant only. A caller serving several tenants passes each of them
 * the budget that is left and stops when a call reports {@link MailOutboxSendResult#failed()}.
 */
@Service
public class MailOutboxSender {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private static final Duration RETRY_DELAY = Duration.ofMinutes(5);
    private static final Duration GIVE_UP_AFTER = Duration.ofHours(24);

    private final MailOutboxRepository mailOutboxRepository;
    private final MailSenderService mailSenderService;
    private final TransactionOperations transactionOperations;
    private final Clock clock;

    MailOutboxSender(MailOutboxRepository mailOutboxRepository, MailSenderService mailSenderService,
                     TransactionOperations transactionOperations, Clock clock) {
        this.mailOutboxRepository = mailOutboxRepository;
        this.mailSenderService = mailSenderService;
        this.transactionOperations = transactionOperations;
        this.clock = clock;
    }

    /**
     * Sends the due mails, oldest first, each in its own transaction, and stops at the first mail that fails.
     *
     * @param max the most mails to send
     * @return how many mails were sent and whether the call stopped at a failure
     */
    public MailOutboxSendResult sendDue(int max) {
        final Instant now = clock.instant();
        final List<Long> dueIds = mailOutboxRepository.findDueIds(now, Limit.of(max));

        int sent = 0;
        for (Long id : dueIds) {
            final Outcome outcome = transactionOperations.execute(status -> sendMail(id, now));
            if (outcome == Outcome.FAILED) {
                return new MailOutboxSendResult(sent, true);
            }
            if (outcome == Outcome.SENT) {
                sent++;
            }
        }
        return new MailOutboxSendResult(sent, false);
    }

    private Outcome sendMail(Long id, Instant now) {
        final Optional<MailOutboxEntity> maybeMail = mailOutboxRepository.findById(id);
        if (maybeMail.isEmpty()) {
            return Outcome.MISSING;
        }

        final MailOutboxEntity mail = maybeMail.get();
        try {
            mailSenderService.send(mail);
        } catch (MailException e) {
            handleFailure(mail, now, e);
            return Outcome.FAILED;
        }
        mailOutboxRepository.delete(mail);
        return Outcome.SENT;
    }

    private void handleFailure(MailOutboxEntity mail, Instant now, MailException exception) {
        if (mail.getCreatedAt().isBefore(now.minus(GIVE_UP_AFTER))) {
            LOG.error("Giving up mail with id {} to {}, it could not be sent for {}", mail.getId(), mail.getRecipient(), GIVE_UP_AFTER, exception);
            mailOutboxRepository.delete(mail);
        } else {
            LOG.warn("Sending mail with id {} failed, retrying after {}", mail.getId(), RETRY_DELAY, exception);
            mail.markFailed(now.plus(RETRY_DELAY));
        }
    }

    private enum Outcome {
        SENT, MISSING, FAILED
    }
}
