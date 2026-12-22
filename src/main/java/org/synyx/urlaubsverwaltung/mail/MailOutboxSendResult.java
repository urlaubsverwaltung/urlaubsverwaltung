package org.synyx.urlaubsverwaltung.mail;

/**
 * What one call of {@link MailOutboxSender#sendDue(int)} did.
 *
 * @param attempted    number of mails handed to the mail server, also the ones it rejected: they count against the limit
 * @param serverFailed whether the call stopped because the mail server failed, not only single mails
 */
public record MailOutboxSendResult(int attempted, boolean serverFailed) {
}
