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
 * the budget that is left and stops when a call reports {@link MailOutboxSendResult#serverFailed()}.
 */
@Service
public class MailOutboxSender {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private static final Duration RETRY_DELAY = Duration.ofMinutes(5);
    private static final Duration GIVE_UP_AFTER = Duration.ofHours(24);
    private static final Duration RESERVED_FOR = Duration.ofHours(1);
    // as long as the lock of the job is held at most, and far below RESERVED_FOR
    private static final Duration MAX_RUN_TIME = Duration.ofMinutes(15);
    private static final int GROUP_SIZE = 10;

    private final MailOutboxRepository mailOutboxRepository;
    private final MailSenderService mailSenderService;
    private final Clock clock;

    MailOutboxSender(MailOutboxRepository mailOutboxRepository, MailSenderService mailSenderService, Clock clock) {
        this.mailOutboxRepository = mailOutboxRepository;
        this.mailSenderService = mailSenderService;
        this.clock = clock;
    }

    /**
     * Sends the due mails, oldest first, in groups over one connection each. A mail that was not sent is tried again
     * later, or given up when it keeps failing for a day. A run that takes too long stops and leaves the rest for later.
     *
     * @param max the most mails to send
     * @return how many mails were handed to the mail server and whether it failed
     */
    public MailOutboxSendResult sendDue(int max) {
        final Instant now = clock.instant();
        final List<Long> dueIds = mailOutboxRepository.findDueIds(now, Limit.of(max));
        if (dueIds.isEmpty()) {
            return new MailOutboxSendResult(0, false);
        }

        // a run on a slow mail server can outlast its lock, the next run must not find the same mails
        mailOutboxRepository.reschedule(dueIds, now.plus(RESERVED_FOR));

        final Instant stopAt = now.plus(MAX_RUN_TIME);
        int attempted = 0;
        for (int start = 0; start < dueIds.size(); start += GROUP_SIZE) {
            final int end = Math.min(start + GROUP_SIZE, dueIds.size());
            final List<MailOutboxEntity> mails = mailOutboxRepository.findByIdInOrderByIdAsc(dueIds.subList(start, end));
            attempted += mails.size();
            final MailSenderResult result = sendGroup(mails);
            final Instant sentAt = clock.instant();
            if (result.serverFailed() || sentAt.isAfter(stopAt)) {
                mailOutboxRepository.reschedule(dueIds.subList(end, dueIds.size()), sentAt.plus(RETRY_DELAY));
                return new MailOutboxSendResult(attempted, result.serverFailed());
            }
        }
        return new MailOutboxSendResult(attempted, false);
    }

    /**
     * Sends the mails and stores the result, so that an interrupted run repeats the mails of one group at most.
     */
    private MailSenderResult sendGroup(List<MailOutboxEntity> mails) {
        final MailSenderResult result = send(mails);
        storeResult(mails, result);
        return result;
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

    private void storeResult(List<MailOutboxEntity> mails, MailSenderResult result) {
        final Instant now = clock.instant();
        final Instant giveUpBefore = now.minus(GIVE_UP_AFTER);
        final Map<MailOutboxEntity, Exception> failedMails = result.failedMails();
        final Map<Boolean, List<MailOutboxEntity>> failedMailsByTooOld = failedMails.keySet().stream()
            .collect(partitioningBy(mail -> isFailingSinceBefore(mail, giveUpBefore)));

        final List<MailOutboxEntity> givenUpMails = failedMailsByTooOld.get(true);
        givenUpMails.forEach(mail -> logGiveUp(mail, failedMails));

        final List<MailOutboxEntity> retriedMails = failedMailsByTooOld.get(false);
        if (!result.serverFailed()) {
            retriedMails.forEach(mail -> logRetry(mail, failedMails));
        }

        final Stream<MailOutboxEntity> sentMails = mails.stream().filter(mail -> !failedMails.containsKey(mail));
        mailOutboxRepository.deleteAllWithIds(idsOf(Stream.concat(sentMails, givenUpMails.stream()).toList()));
        mailOutboxRepository.rescheduleFailed(idsOf(retriedMails), now, now.plus(RETRY_DELAY));
    }

    private static boolean isFailingSinceBefore(MailOutboxEntity mail, Instant instant) {
        // the age of the mail does not count, it may have waited for the application to start again
        final Instant firstFailedAt = mail.getFirstFailedAt();
        return firstFailedAt != null && firstFailedAt.isBefore(instant);
    }

    private static List<Long> idsOf(List<MailOutboxEntity> mails) {
        return mails.stream()
            .map(MailOutboxEntity::getId)
            .sorted()
            .toList();
    }

    private static void logRetry(MailOutboxEntity mail, Map<MailOutboxEntity, Exception> failedMails) {
        LOG.warn("Sending mail with id {} failed, trying again after {}: {}", mail.getId(), RETRY_DELAY, failedMails.get(mail).getMessage());
    }

    private static void logGiveUp(MailOutboxEntity mail, Map<MailOutboxEntity, Exception> failedMails) {
        LOG.error("Giving up mail with id {} to {}, it could not be sent for {}", mail.getId(), mail.getRecipient(), GIVE_UP_AFTER, failedMails.get(mail));
    }
}
