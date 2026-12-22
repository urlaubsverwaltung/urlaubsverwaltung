package org.synyx.urlaubsverwaltung.mail;

import java.util.Map;

/**
 * @param failedMails  the mails that were not sent, with the reason
 * @param serverFailed whether the connection to the mail server failed or it did not answer in time, not only single mails
 */
record MailSenderResult(Map<MailOutboxEntity, Exception> failedMails, boolean serverFailed) {
}
