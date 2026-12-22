package org.synyx.urlaubsverwaltung;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.transaction.BeforeTransaction;

import static com.icegreen.greenmail.util.ServerSetupTest.SMTP_IMAP;

/**
 * For tests that receive the sent mails with GreenMail. Only their contexts send the mails of the outbox. A test that is
 * not transactional has to delete the mails of other tests itself.
 */
@TestPropertySource(properties = {"spring.mail.port=3025", "spring.mail.host=localhost", "uv.mail.sendInterval=100ms", "uv.mail.maxPerMinute=60000"})
public abstract class MailTestContainersBase extends SingleTenantTestContainersBase {

    @RegisterExtension
    protected static final GreenMailExtension greenMail = new GreenMailExtension(SMTP_IMAP);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeTransaction
    void deleteMailsOfOtherTests() {
        // the test contexts share one database, rows of other test classes must not reach this GreenMail
        jdbcTemplate.update("delete from mail_outbox");
    }
}
