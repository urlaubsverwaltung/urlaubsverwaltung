package org.synyx.urlaubsverwaltung.mail;

/**
 * What one call of {@link MailOutboxSender#sendDue(int)} did.
 *
 * @param sent   number of mails the mail server accepted
 * @param failed whether the call stopped because a mail could not be sent
 */
public record MailOutboxSendResult(int sent, boolean failed) {
}
