package org.synyx.urlaubsverwaltung.mail;

import org.slf4j.Logger;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static java.lang.invoke.MethodHandles.lookup;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.partitioningBy;
import static java.util.stream.Collectors.toMap;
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
    private final Clock clock;

    MailOutboxSender(MailOutboxRepository mailOutboxRepository, MailSenderService mailSenderService, Clock clock) {
        this.mailOutboxRepository = mailOutboxRepository;
        this.mailSenderService = mailSenderService;
        this.clock = clock;
    }

    /**
     * Sends the due mails, oldest first, over one connection. A mail that was not sent is tried again later, or
     * given up when it is older than a day.
     *
     * @param max the most mails to send
     * @return how many mails were sent and whether the mail server failed
     */
    public MailOutboxSendResult sendDue(int max) {
        final Instant now = clock.instant();
        final List<Long> dueIds = mailOutboxRepository.findDueIds(now, Limit.of(max));
        if (dueIds.isEmpty()) {
            return new MailOutboxSendResult(0, false);
        }

        final List<MailOutboxEntity> dueMails = mailOutboxRepository.findByIdInOrderByIdAsc(dueIds);
        final MailSenderResult result = send(dueMails);
        final Map<MailOutboxEntity, Exception> failedMails = result.failedMails();
        if (!result.serverFailed()) {
            failedMails.forEach(MailOutboxSender::logRetry);
        }

        final List<MailOutboxEntity> sentMails = dueMails.stream()
            .filter(mail -> !failedMails.containsKey(mail))
            .toList();
        retryOrGiveUp(sentMails, failedMails, now);
        return new MailOutboxSendResult(sentMails.size(), result.serverFailed());
    }

    private MailSenderResult send(List<MailOutboxEntity> mails) {
        MailSenderResult result;
        try {
            result = mailSenderService.send(mails);
        } catch (RuntimeException e) {
            // not known which mails were sent, so all of them are tried again
            result = new MailSenderResult(mails.stream().collect(toMap(identity(), _ -> e)), true);
        }

        if (result.serverFailed()) {
            final String reason = result.failedMails().values().stream().findFirst().map(Exception::getMessage).orElse("");
            LOG.warn("Mail server failed, trying {} mails again after {}: {}", result.failedMails().size(), RETRY_DELAY, reason);
        }
        return result;
    }

    private void retryOrGiveUp(List<MailOutboxEntity> sentMails, Map<MailOutboxEntity, Exception> failedMails, Instant now) {
        final Instant giveUpBefore = now.minus(GIVE_UP_AFTER);
        final Map<Boolean, List<MailOutboxEntity>> failedMailsByTooOld = failedMails.keySet().stream()
            .collect(partitioningBy(mail -> mail.getCreatedAt().isBefore(giveUpBefore)));
        final List<MailOutboxEntity> givenUpMails = failedMailsByTooOld.get(true);
        givenUpMails.forEach(mail -> logGiveUp(mail, failedMails.get(mail)));

        mailOutboxRepository.deleteAllWithIds(idsOf(Stream.concat(sentMails.stream(), givenUpMails.stream()).toList()));
        mailOutboxRepository.reschedule(idsOf(failedMailsByTooOld.get(false)), now.plus(RETRY_DELAY));
    }

    private static List<Long> idsOf(List<MailOutboxEntity> mails) {
        return mails.stream()
            .map(MailOutboxEntity::getId)
            .sorted()
            .toList();
    }

    private static void logRetry(MailOutboxEntity mail, Exception exception) {
        LOG.warn("Sending mail with id {} failed, trying again after {}: {}", mail.getId(), RETRY_DELAY, exception.getMessage());
    }

    private static void logGiveUp(MailOutboxEntity mail, Exception exception) {
        LOG.error("Giving up mail with id {} to {}, it could not be sent for {}", mail.getId(), mail.getRecipient(), GIVE_UP_AFTER, exception);
    }
}
