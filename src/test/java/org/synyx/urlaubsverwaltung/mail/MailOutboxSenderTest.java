package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.MessagingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static java.time.ZoneOffset.UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailOutboxSenderTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final Instant RETRY_AT = NOW.plus(Duration.ofMinutes(5));

    private MailOutboxSender sut;

    @Mock
    private MailOutboxRepository mailOutboxRepository;
    @Mock
    private MailSenderService mailSenderService;

    @BeforeEach
    void setUp() {
        sut = new MailOutboxSender(mailOutboxRepository, mailSenderService, Clock.fixed(NOW, UTC));
    }

    @Test
    void sendsDueMailsAndDeletesThem() {
        final MailOutboxEntity first = mail(1L, NOW);
        final MailOutboxEntity second = mail(2L, NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L, 2L))).thenReturn(List.of(first, second));
        when(mailSenderService.send(List.of(first, second))).thenReturn(new MailSenderResult(Map.of(), false));

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(2, false));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(1L, 2L));
        verify(mailOutboxRepository).reschedule(List.of(), RETRY_AT);
    }

    @Test
    void asksForAtMostMaxDueMails() {
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(3))).thenReturn(List.of());

        final MailOutboxSendResult result = sut.sendDue(3);

        assertThat(result).isEqualTo(new MailOutboxSendResult(0, false));
        verifyNoInteractions(mailSenderService);
    }

    @Test
    void retriesTheMailTheServerRejectedAndDeletesTheOthers() {
        final MailOutboxEntity rejected = mail(1L, NOW);
        final MailOutboxEntity accepted = mail(2L, NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L, 2L))).thenReturn(List.of(rejected, accepted));
        when(mailSenderService.send(List.of(rejected, accepted))).thenReturn(rejected(rejected));

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(1, false));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(2L));
        verify(mailOutboxRepository).reschedule(List.of(1L), RETRY_AT);
    }

    @Test
    void givesUpOnRejectedMailOlderThan24Hours() {
        final MailOutboxEntity old = mail(1L, NOW.minus(Duration.ofHours(24)).minusSeconds(1));
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(old));
        when(mailSenderService.send(List.of(old))).thenReturn(rejected(old));

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(0, false));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(1L));
        verify(mailOutboxRepository).reschedule(List.of(), RETRY_AT);
    }

    @Test
    void retriesRejectedMailOf24HoursExactly() {
        final MailOutboxEntity mail = mail(1L, NOW.minus(Duration.ofHours(24)));
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(mail));
        when(mailSenderService.send(List.of(mail))).thenReturn(rejected(mail));

        sut.sendDue(10);

        verify(mailOutboxRepository).reschedule(List.of(1L), RETRY_AT);
        verify(mailOutboxRepository, never()).deleteAllWithIds(List.of(1L));
    }

    @Test
    void retriesTheUnsentMailsAndReportsFailureWhenTheConnectionFails() {
        final MailOutboxEntity sent = mail(1L, NOW);
        final MailOutboxEntity unsent = mail(2L, NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L, 2L))).thenReturn(List.of(sent, unsent));
        when(mailSenderService.send(List.of(sent, unsent))).thenReturn(new MailSenderResult(Map.of(unsent, new MessagingException("connection refused")), true));

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(1, true));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(1L));
        verify(mailOutboxRepository).reschedule(List.of(2L), RETRY_AT);
    }

    @Test
    void retriesAllMailsAndReportsFailureWhenNothingIsKnownAboutTheSentMails() {
        final MailOutboxEntity mail = mail(1L, NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(mail));
        when(mailSenderService.send(any())).thenThrow(new MailAuthenticationException("login failed"));

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(0, true));
        verify(mailOutboxRepository).reschedule(List.of(1L), RETRY_AT);
    }

    @Test
    void skipsMailDeletedMeanwhile() {
        final MailOutboxEntity remaining = mail(2L, NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L, 2L))).thenReturn(List.of(remaining));
        when(mailSenderService.send(List.of(remaining))).thenReturn(new MailSenderResult(Map.of(), false));

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(1, false));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(2L));
    }

    private static MailSenderResult rejected(MailOutboxEntity mail) {
        return new MailSenderResult(Map.of(mail, new MessagingException("550 mailbox unavailable")), false);
    }

    private static MailOutboxEntity mail(Long id, Instant createdAt) {
        final MailOutboxEntity mail = new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text", List.of(), createdAt);
        ReflectionTestUtils.setField(mail, "id", id);
        return mail;
    }
}
