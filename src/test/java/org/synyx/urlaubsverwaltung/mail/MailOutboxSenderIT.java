package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.synyx.urlaubsverwaltung.MailTestContainersBase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static java.time.ZoneOffset.UTC;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class MailOutboxSenderIT extends MailTestContainersBase {

    // the outbox job of the mail IT contexts runs on the real clock and must not send the mail of this test
    private static final Instant FUTURE = Instant.parse("2999-01-01T10:00:00Z");
    private static final Instant RETRY_AT = FUTURE.plus(Duration.ofMinutes(5));

    @Autowired
    private MailOutboxRepository mailOutboxRepository;
    @Autowired
    private MailSenderService mailSenderService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void deleteRowsOfOtherTests() {
        // on the clock of this test the rows other test classes left behind are due as well
        jdbcTemplate.update("delete from mail_outbox");
    }

    @Test
    void keepsMailWhileTheMailServerIsDownAndSendsItOnceItIsBack() throws Exception {
        final MailOutboxEntity mail = new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans@example.org", "subject", "text", List.of(), FUTURE);
        final Long id = mailOutboxRepository.save(mail).getId();

        greenMail.stop();
        final MailOutboxSendResult resultWhileDown = senderAt(FUTURE).sendDue(10);

        assertThat(resultWhileDown).isEqualTo(new MailOutboxSendResult(1, true));
        assertThat(mailOutboxRepository.findById(id).orElseThrow().getSendAfter()).isEqualTo(RETRY_AT);

        greenMail.start();
        final MailOutboxSendResult resultWhenBack = senderAt(RETRY_AT).sendDue(10);
        final MailOutboxSendResult resultAfterwards = senderAt(RETRY_AT.plus(Duration.ofDays(1))).sendDue(10);

        assertThat(resultWhenBack).isEqualTo(new MailOutboxSendResult(1, false));
        assertThat(resultAfterwards).isEqualTo(new MailOutboxSendResult(0, false));
        assertThat(mailOutboxRepository.findById(id)).isEmpty();
        final MimeMessage[] receivedMails = greenMail.getReceivedMessagesForDomain("hans@example.org");
        assertThat(receivedMails).hasSize(1);
        assertThat(receivedMails[0].getSubject()).isEqualTo("subject");
    }

    @Test
    void leavesMailsNotTriedDueWhenTheMailServerIsDown() {
        final List<MailOutboxEntity> mails = IntStream.range(0, 12).mapToObj(MailOutboxSenderIT::mail).toList();
        mailOutboxRepository.saveAll(mails);

        greenMail.stop();
        final MailOutboxSendResult resultWhileDown = senderAt(FUTURE).sendDue(100);

        assertThat(resultWhileDown).isEqualTo(new MailOutboxSendResult(5, true));
        assertThat(mailOutboxRepository.findDueIds(FUTURE, Limit.of(100))).hasSize(7);

        greenMail.start();
        assertThat(senderAt(FUTURE).sendDue(100)).isEqualTo(new MailOutboxSendResult(7, false));
        assertThat(senderAt(RETRY_AT).sendDue(100)).isEqualTo(new MailOutboxSendResult(5, false));
        assertThat(greenMail.getReceivedMessages()).hasSize(12);
        assertThat(mailOutboxRepository.count()).isZero();
    }

    private static MailOutboxEntity mail(int number) {
        return new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans" + number + "@example.org", "subject", "text", List.of(), FUTURE);
    }

    private MailOutboxSender senderAt(Instant instant) {
        return new MailOutboxSender(mailOutboxRepository, mailSenderService, Clock.fixed(instant, UTC));
    }
}
