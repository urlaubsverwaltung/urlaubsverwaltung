package org.synyx.urlaubsverwaltung.mail;

import jakarta.persistence.Embeddable;

@Embeddable
@SuppressWarnings("java:S6218") // attachments are never compared, so equals does not need the content of the array
record MailOutboxAttachment(String name, byte[] content) {
}
