package org.synyx.urlaubsverwaltung.mail;

import org.junit.jupiter.api.AfterEach;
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

    @AfterEach
    void deleteMails() {
        sut.deleteAll();
    }

    @Test
    void findsDueIdsOldestFirstUpToTheLimit() {
        final Instant now = FUTURE;
        final Long first = sut.save(mail("a@example.org", now.minusSeconds(60))).getId();
        final Long second = sut.save(mail("b@example.org", now)).getId();
        sut.save(mail("c@example.org", now.minusSeconds(30)));
        final MailOutboxEntity notDue = mail("d@example.org", now);
        notDue.markFailed(now.plusSeconds(300));
        sut.save(notDue);

        assertThat(sut.findDueIds(now, Limit.of(2))).containsExactly(first, second);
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

    @Test
    void deletingAMailDeletesItsAttachments() {
        final List<MailOutboxAttachment> attachments = List.of(new MailOutboxAttachment("a.ics", "A".getBytes(UTF_8)));
        final MailOutboxEntity saved = sut.save(new MailOutboxEntity("from", "replyTo", "a@example.org", "subject", "body", attachments, FUTURE));

        sut.deleteById(saved.getId());

        assertThat(jdbcTemplate.queryForObject("select count(*) from mail_outbox_attachment", Integer.class)).isZero();
    }

    private static MailOutboxEntity mail(String recipient, Instant createdAt) {
        return new MailOutboxEntity("from", "replyTo", recipient, "subject", "body", List.of(), createdAt);
    }

    private static MailOutboxEntity initialized(MailOutboxEntity mail) {
        mail.getAttachments().size();
        return mail;
    }
}
