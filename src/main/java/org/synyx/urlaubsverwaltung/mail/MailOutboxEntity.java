package org.synyx.urlaubsverwaltung.mail;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.SequenceGenerator;
import org.jspecify.annotations.Nullable;
import org.synyx.urlaubsverwaltung.tenancy.tenant.AbstractTenantAwareEntity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static jakarta.persistence.GenerationType.SEQUENCE;

/**
 * A rendered mail to one recipient that waits in the outbox until it is sent.
 */
@Entity(name = "mail_outbox")
public class MailOutboxEntity extends AbstractTenantAwareEntity {

    @Id
    @Column(name = "id", unique = true, nullable = false, updatable = false)
    @GeneratedValue(strategy = SEQUENCE, generator = "mail_outbox_generator")
    @SequenceGenerator(name = "mail_outbox_generator", sequenceName = "mail_outbox_id_seq", allocationSize = 1)
    private Long id;

    private String sender;
    private String replyTo;
    private String recipient;
    private String subject;
    private String body;

    @ElementCollection
    @CollectionTable(name = "mail_outbox_attachment", joinColumns = @JoinColumn(name = "mail_outbox_id"))
    @OrderColumn(name = "position")
    private List<MailOutboxAttachment> attachments = new ArrayList<>();

    private Instant createdAt;
    private Instant sendAfter;
    private Instant firstFailedAt;

    protected MailOutboxEntity() {
        // for JPA
    }

    MailOutboxEntity(String sender, String replyTo, String recipient, String subject, String body, List<MailOutboxAttachment> attachments, Instant createdAt) {
        this.sender = sender;
        this.replyTo = replyTo;
        this.recipient = recipient;
        this.subject = subject;
        this.body = body;
        this.attachments = new ArrayList<>(attachments);
        this.createdAt = createdAt;
        this.sendAfter = createdAt;
    }

    Long getId() {
        return id;
    }

    String getSender() {
        return sender;
    }

    String getReplyTo() {
        return replyTo;
    }

    String getRecipient() {
        return recipient;
    }

    String getSubject() {
        return subject;
    }

    String getBody() {
        return body;
    }

    List<MailOutboxAttachment> getAttachments() {
        return attachments;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    Instant getSendAfter() {
        return sendAfter;
    }

    /**
     * @return when sending the mail failed for the first time, {@code null} when it did not fail yet
     */
    @Nullable
    Instant getFirstFailedAt() {
        return firstFailedAt;
    }
}
