package org.synyx.urlaubsverwaltung.mail;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionOperations;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;

import java.time.Instant;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class MailOutboxRepositoryIT extends SingleTenantTestContainersBase {

    // the test contexts share one database and a cached mail IT context sends due rows every 100 ms on the real clock
    private static final Instant FUTURE = Instant.parse("2999-01-01T10:00:00Z");

    @Autowired
    private MailOutboxRepository sut;
    @Autowired
    private TransactionOperations transactionOperations;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void deleteMailsOfOtherTests() {
        // other test classes leave rows that their job never sends
        jdbcTemplate.update("delete from mail_outbox");
    }

    @Test
    void findsDueIdsOldestFirstUpToTheLimit() {
        final Instant now = FUTURE;
        final Long first = sut.save(mail("a@example.org", now.minusSeconds(60))).getId();
        final Long second = sut.save(mail("b@example.org", now)).getId();
        sut.save(mail("c@example.org", now.minusSeconds(30)));
        final Long notDue = sut.save(mail("d@example.org", now)).getId();
        sut.reschedule(List.of(notDue), now.plusSeconds(300));

        assertThat(sut.findDueIds(now, Limit.of(2))).containsExactly(first, second);
    }

    @Test
    void loadsMailsWithIdsInOrderWithTheirAttachments() {
        final List<MailOutboxAttachment> attachments = List.of(new MailOutboxAttachment("a.ics", "A".getBytes(UTF_8)));
        final Long first = sut.save(new MailOutboxEntity("from", "replyTo", "a@example.org", "subject", "body", attachments, FUTURE)).getId();
        final Long second = sut.save(mail("b@example.org", FUTURE)).getId();
        sut.save(mail("c@example.org", FUTURE));

        final List<MailOutboxEntity> loaded = sut.findByIdInOrderByIdAsc(List.of(second, first));

        assertThat(loaded).extracting(MailOutboxEntity::getId).containsExactly(first, second);
        // loaded outside of a transaction, so the attachments must come with the mails
        assertThat(loaded.getFirst().getAttachments()).extracting(MailOutboxAttachment::name).containsExactly("a.ics");
    }

    @Test
    void reschedulesMailsWithIds() {
        final Long rescheduled = sut.save(mail("a@example.org", FUTURE)).getId();
        final Long other = sut.save(mail("b@example.org", FUTURE)).getId();

        sut.reschedule(List.of(rescheduled), FUTURE.plusSeconds(300));

        assertThat(sut.findById(rescheduled).orElseThrow().getSendAfter()).isEqualTo(FUTURE.plusSeconds(300));
        assertThat(sut.findById(other).orElseThrow().getSendAfter()).isEqualTo(FUTURE);
    }

    @Test
    void keepsTheFirstFailureWhenMailFailsAgain() {
        final Long failed = sut.save(mail("a@example.org", FUTURE)).getId();
        final Long other = sut.save(mail("b@example.org", FUTURE)).getId();

        sut.rescheduleFailed(List.of(failed), FUTURE, FUTURE.plusSeconds(300));
        sut.rescheduleFailed(List.of(failed), FUTURE.plusSeconds(300), FUTURE.plusSeconds(600));

        final MailOutboxEntity loaded = sut.findById(failed).orElseThrow();
        assertThat(loaded.getFirstFailedAt()).isEqualTo(FUTURE);
        assertThat(loaded.getSendAfter()).isEqualTo(FUTURE.plusSeconds(600));
        assertThat(sut.findById(other).orElseThrow().getFirstFailedAt()).isNull();
    }

    @Test
    void deletesMailsWithIdsAndTheirAttachments() {
        final List<MailOutboxAttachment> attachments = List.of(new MailOutboxAttachment("a.ics", "A".getBytes(UTF_8)));
        final Long deleted = sut.save(new MailOutboxEntity("from", "replyTo", "a@example.org", "subject", "body", attachments, FUTURE)).getId();
        final Long other = sut.save(mail("b@example.org", FUTURE)).getId();

        sut.deleteAllWithIds(List.of(deleted));

        assertThat(sut.findAll()).extracting(MailOutboxEntity::getId).containsExactly(other);
        assertThat(jdbcTemplate.queryForObject("select count(*) from mail_outbox_attachment", Integer.class)).isZero();
    }

    @Test
    void acceptsEmptyIdsForBulkChanges() {
        final Long id = sut.save(mail("a@example.org", FUTURE)).getId();

        sut.reschedule(List.of(), FUTURE.plusSeconds(300));
        sut.rescheduleFailed(List.of(), FUTURE, FUTURE.plusSeconds(300));
        sut.deleteAllWithIds(List.of());

        assertThat(sut.findById(id).orElseThrow().getSendAfter()).isEqualTo(FUTURE);
    }

    @Test
    void keepsAttachmentsInOrder() {
        final List<MailOutboxAttachment> attachments = List.of(
            new MailOutboxAttachment("b.csv", "B".getBytes(UTF_8)),
            new MailOutboxAttachment("a.ics", "A".getBytes(UTF_8))
        );
        final MailOutboxEntity saved = sut.save(new MailOutboxEntity("from", "replyTo", "a@example.org", "subject", "body", attachments, FUTURE));

        final MailOutboxEntity loaded = transactionOperations.execute(status -> initialized(sut.findById(saved.getId()).orElseThrow()));

        assertThat(loaded.getAttachments()).extracting(MailOutboxAttachment::name).containsExactly("b.csv", "a.ics");
        assertThat(loaded.getAttachments().getFirst().content()).isEqualTo("B".getBytes(UTF_8));
    }

    private static MailOutboxEntity mail(String recipient, Instant createdAt) {
        return new MailOutboxEntity("from", "replyTo", recipient, "subject", "body", List.of(), createdAt);
    }

    private static MailOutboxEntity initialized(MailOutboxEntity mail) {
        mail.getAttachments().size();
        return mail;
    }
}
