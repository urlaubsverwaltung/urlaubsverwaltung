package org.synyx.urlaubsverwaltung.mail;

import org.slf4j.Logger;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static java.lang.invoke.MethodHandles.lookup;
import static java.util.function.Function.identity;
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
    // the lock of the job is held for this time at most, far below RESERVED_FOR
    static final Duration MAX_RUN_TIME = Duration.ofMinutes(15);
    // a server that stops answering costs one read timeout per mail of a group, together less than MAX_RUN_TIME
    private static final int GROUP_SIZE = 5;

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
     * later, or given up when it keeps failing for a day. The run stops when the mail server fails or when it takes too
     * long, the mails not tried yet stay due for the next run.
     *
     * @param max the most mails to send
     * @return how many mails were tried and whether the mail server failed
     */
    public MailOutboxSendResult sendDue(int max) {
        final Instant stopAt = clock.instant().plus(MAX_RUN_TIME);
        int attempted = 0;
        while (attempted < max && clock.instant().isBefore(stopAt)) {
            final List<MailOutboxEntity> mails = reserveNextGroup(max - attempted);
            if (mails.isEmpty()) {
                break;
            }
            attempted += mails.size();
            if (sendGroup(mails).serverFailed()) {
                return new MailOutboxSendResult(attempted, true);
            }
        }
        return new MailOutboxSendResult(attempted, false);
    }

    /**
     * Reserves the mails, because sending them on a slow mail server can outlast the lock of the job. Another run must
     * not find the same mails then.
     */
    private List<MailOutboxEntity> reserveNextGroup(int max) {
        final Instant now = clock.instant();
        final List<Long> ids = mailOutboxRepository.findDueIds(now, Limit.of(Math.min(max, GROUP_SIZE)));
        if (ids.isEmpty()) {
            return List.of();
        }
        mailOutboxRepository.reschedule(ids, now.plus(RESERVED_FOR));
        return mailOutboxRepository.findByIdInOrderByIdAsc(ids);
    }

    /**
     * Sends the mails and stores the result, so that an interrupted run repeats the mails of one group at most.
     */
    private MailSenderResult sendGroup(List<MailOutboxEntity> mails) {
        final MailSenderResult result = send(mails);
        if (result.serverFailed()) {
            logServerFailure(result);
        }
        storeResult(mails, result);
        return result;
    }

    private MailSenderResult send(List<MailOutboxEntity> mails) {
        try {
            return mailSenderService.send(mails);
        } catch (RuntimeException e) {
            // not known which mails were sent, so all of them are tried again
            return new MailSenderResult(mails.stream().collect(toMap(identity(), _ -> e)), true);
        }
    }

    private void storeResult(List<MailOutboxEntity> mails, MailSenderResult result) {
        final Instant now = clock.instant();
        final Instant giveUpBefore = now.minus(GIVE_UP_AFTER);
        final List<Long> finishedIds = new ArrayList<>();
        final List<Long> retriedIds = new ArrayList<>();

        for (MailOutboxEntity mail : mails) {
            final Exception failure = result.failedMails().get(mail);
            if (failure == null) {
                finishedIds.add(mail.getId());
            } else if (isFailingSinceBefore(mail, giveUpBefore)) {
                logGiveUp(mail, failure);
                finishedIds.add(mail.getId());
            } else {
                if (!result.serverFailed()) {
                    logRetry(mail, failure);
                }
                retriedIds.add(mail.getId());
            }
        }

        mailOutboxRepository.deleteAllWithIds(finishedIds);
        mailOutboxRepository.rescheduleFailed(retriedIds, now, now.plus(RETRY_DELAY));
    }

    private static boolean isFailingSinceBefore(MailOutboxEntity mail, Instant instant) {
        // the age of the mail does not count, it may have waited for the application to start again
        final Instant firstFailedAt = mail.getFirstFailedAt();
        return firstFailedAt != null && firstFailedAt.isBefore(instant);
    }

    private static void logServerFailure(MailSenderResult result) {
        final String reason = result.failedMails().values().stream().findFirst().map(Exception::getMessage).orElse("");
        LOG.warn("Mail server failed, {} mails were not sent: {}", result.failedMails().size(), reason);
    }

    private static void logRetry(MailOutboxEntity mail, Exception failure) {
        LOG.warn("Sending mail with id {} failed, trying again after {}: {}", mail.getId(), RETRY_DELAY, failure.getMessage());
    }

    private static void logGiveUp(MailOutboxEntity mail, Exception failure) {
        LOG.error("Giving up mail with id {} to {}, it could not be sent for {}", mail.getId(), mail.getRecipient(), GIVE_UP_AFTER, failure);
    }
}
