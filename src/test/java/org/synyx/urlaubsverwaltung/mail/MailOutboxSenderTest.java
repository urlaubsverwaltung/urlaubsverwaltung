package org.synyx.urlaubsverwaltung.mail;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.mail.MailSendException;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static java.time.ZoneOffset.UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailOutboxSenderTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private MailOutboxSender sut;

    @Mock
    private MailOutboxRepository mailOutboxRepository;
    @Mock
    private MailSenderService mailSenderService;

    @BeforeEach
    void setUp() {
        sut = new MailOutboxSender(mailOutboxRepository, mailSenderService, TransactionOperations.withoutTransaction(), Clock.fixed(NOW, UTC));
    }

    @Test
    void sendsDueMailsAndDeletesThem() {
        final MailOutboxEntity first = mail(NOW);
        final MailOutboxEntity second = mail(NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findById(1L)).thenReturn(Optional.of(first));
        when(mailOutboxRepository.findById(2L)).thenReturn(Optional.of(second));

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(2, false));
        final InOrder inOrder = inOrder(mailSenderService, mailOutboxRepository);
        inOrder.verify(mailSenderService).send(first);
        inOrder.verify(mailOutboxRepository).delete(first);
        inOrder.verify(mailSenderService).send(second);
        inOrder.verify(mailOutboxRepository).delete(second);
    }

    @Test
    void asksForAtMostMaxDueMails() {
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(3))).thenReturn(List.of());

        final MailOutboxSendResult result = sut.sendDue(3);

        assertThat(result).isEqualTo(new MailOutboxSendResult(0, false));
    }

    @Test
    void stopsAtFirstFailureAndLeavesTheRestDue() {
        final MailOutboxEntity first = mail(NOW);
        final MailOutboxEntity failing = mail(NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L, 2L, 3L));
        when(mailOutboxRepository.findById(1L)).thenReturn(Optional.of(first));
        when(mailOutboxRepository.findById(2L)).thenReturn(Optional.of(failing));
        doNothing().when(mailSenderService).send(first);
        doThrow(new MailSendException("down")).when(mailSenderService).send(failing);

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(1, true));
        verify(mailOutboxRepository, never()).findById(3L);
        verify(mailOutboxRepository, never()).delete(failing);
        assertThat(failing.getSendAfter()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
    }

    @Test
    void givesUpOnFailedMailOlderThan24Hours() {
        final MailOutboxEntity old = mail(NOW.minus(Duration.ofHours(24)).minusSeconds(1));
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findById(1L)).thenReturn(Optional.of(old));
        doThrow(new MailSendException("550 mailbox unavailable")).when(mailSenderService).send(old);

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(0, true));
        verify(mailOutboxRepository).delete(old);
    }

    @Test
    void retriesFailedMailOf24HoursExactly() {
        final MailOutboxEntity mail = mail(NOW.minus(Duration.ofHours(24)));
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findById(1L)).thenReturn(Optional.of(mail));
        doThrow(new MailSendException("down")).when(mailSenderService).send(mail);

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(0, true));
        verify(mailOutboxRepository, never()).delete(any());
        assertThat(mail.getSendAfter()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
    }

    @Test
    void skipsRowDeletedMeanwhile() {
        final MailOutboxEntity mail = mail(NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(10))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findById(1L)).thenReturn(Optional.empty());
        when(mailOutboxRepository.findById(2L)).thenReturn(Optional.of(mail));

        final MailOutboxSendResult result = sut.sendDue(10);

        assertThat(result).isEqualTo(new MailOutboxSendResult(1, false));
        verify(mailSenderService).send(mail);
    }

    private static MailOutboxEntity mail(Instant createdAt) {
        return new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text", List.of(), createdAt);
    }
}
