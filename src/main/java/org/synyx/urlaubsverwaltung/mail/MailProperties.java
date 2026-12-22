package org.synyx.urlaubsverwaltung.mail;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.hibernate.validator.constraints.URL;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties("uv.mail")
public class MailProperties {

    @Email
    @NotEmpty
    private String from;

    @NotEmpty
    private String fromDisplayName;

    @Email
    @NotEmpty
    private String replyTo;

    @NotEmpty
    private String replyToDisplayName;

    @URL
    private String applicationUrl;

    /**
     * Maximum number of mails sent per minute on average, over all instances. A run sends its share at full speed, so
     * two runs within the same minute can exceed it for a moment.
     */
    @Positive
    private int maxPerMinute = 600;

    /**
     * Time between two runs that send the mails of the outbox. A mail waits longer when more
     * mails are due than one run may send, or when it is tried again.
     */
    @NotNull
    private Duration sendInterval = Duration.ofSeconds(10);

    public String getFrom() {
        return from;
    }

    public void setFrom(String from) {
        this.from = from;
    }

    public String getFromDisplayName() {
        return fromDisplayName;
    }

    public void setFromDisplayName(String fromDisplayName) {
        this.fromDisplayName = fromDisplayName;
    }

    public String getReplyTo() {
        return replyTo;
    }

    public void setReplyTo(String replyTo) {
        this.replyTo = replyTo;
    }

    public String getReplyToDisplayName() {
        return replyToDisplayName;
    }

    public void setReplyToDisplayName(String replyToDisplayName) {
        this.replyToDisplayName = replyToDisplayName;
    }

    public String getApplicationUrl() {
        return applicationUrl;
    }

    public void setApplicationUrl(String applicationUrl) {
        this.applicationUrl = applicationUrl;
    }

    public int getMaxPerMinute() {
        return maxPerMinute;
    }

    public void setMaxPerMinute(int maxPerMinute) {
        this.maxPerMinute = maxPerMinute;
    }

    public Duration getSendInterval() {
        return sendInterval;
    }

    public void setSendInterval(Duration sendInterval) {
        this.sendInterval = sendInterval;
    }

    /**
     * @return the most mails one run may send, the share of {@code maxPerMinute} of one send interval. A run sends at
     * full speed, so it is never more than {@code maxPerMinute}, however long the interval is.
     */
    public int getMailsPerSendInterval() {
        return (int) Math.min(maxPerMinute, maxPerMinute * sendInterval.toMillis() / Duration.ofMinutes(1).toMillis());
    }

    @AssertTrue(message = "maxPerMinute and sendInterval must allow at least one mail per send interval")
    public boolean isAtLeastOneMailPerSendInterval() {
        return sendInterval == null || getMailsPerSendInterval() >= 1;
    }
}
