package org.synyx.urlaubsverwaltung.mail;

import jakarta.persistence.Embeddable;

@Embeddable
record MailOutboxAttachment(String name, byte[] content) {
}
