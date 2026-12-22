package org.synyx.urlaubsverwaltung.mail;

import jakarta.mail.MessagingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.LongStream;

import static java.time.ZoneOffset.UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailOutboxSenderTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final Instant RETRY_AT = NOW.plus(Duration.ofMinutes(5));
    private static final Instant RESERVED_UNTIL = NOW.plus(Duration.ofHours(1));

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
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L, 2L))).thenReturn(List.of(first, second));
        when(mailSenderService.send(List.of(first, second))).thenReturn(new MailSenderResult(Map.of(), false));

        final MailOutboxSendResult result = sut.sendDue(5);

        assertThat(result).isEqualTo(new MailOutboxSendResult(2, false));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(1L, 2L));
        verify(mailOutboxRepository).rescheduleFailed(List.of(), NOW, RETRY_AT);
    }

    @Test
    void reservesTheDueMailsBeforeSendingThem() {
        final MailOutboxEntity mail = mail(1L, NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(mail));
        when(mailSenderService.send(List.of(mail))).thenReturn(new MailSenderResult(Map.of(), false));

        sut.sendDue(5);

        final InOrder inOrder = inOrder(mailOutboxRepository, mailSenderService);
        inOrder.verify(mailOutboxRepository).reschedule(List.of(1L), RESERVED_UNTIL);
        inOrder.verify(mailSenderService).send(List.of(mail));
        inOrder.verify(mailOutboxRepository).deleteAllWithIds(List.of(1L));
    }

    @Test
    void deletesTheSentMailsOfAGroupBeforeSendingTheNextOne() {
        final List<Long> firstIds = ids(1, 5);
        final List<MailOutboxEntity> firstGroup = mails(firstIds);
        final List<MailOutboxEntity> secondGroup = mails(List.of(6L));
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(firstIds, List.of(6L), List.of());
        when(mailOutboxRepository.findByIdInOrderByIdAsc(firstIds)).thenReturn(firstGroup);
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(6L))).thenReturn(secondGroup);
        when(mailSenderService.send(any())).thenReturn(new MailSenderResult(Map.of(), false));

        final MailOutboxSendResult result = sut.sendDue(20);

        assertThat(result).isEqualTo(new MailOutboxSendResult(6, false));
        final InOrder inOrder = inOrder(mailOutboxRepository, mailSenderService);
        inOrder.verify(mailOutboxRepository).reschedule(firstIds, RESERVED_UNTIL);
        inOrder.verify(mailSenderService).send(firstGroup);
        inOrder.verify(mailOutboxRepository).deleteAllWithIds(firstIds);
        inOrder.verify(mailOutboxRepository).reschedule(List.of(6L), RESERVED_UNTIL);
        inOrder.verify(mailSenderService).send(secondGroup);
        inOrder.verify(mailOutboxRepository).deleteAllWithIds(List.of(6L));
    }

    @Test
    void stopsWhenTheServerFailsAndLeavesTheOtherMailsDue() {
        final List<Long> firstIds = ids(1, 5);
        final List<MailOutboxEntity> firstGroup = mails(firstIds);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(firstIds);
        when(mailOutboxRepository.findByIdInOrderByIdAsc(firstIds)).thenReturn(firstGroup);
        when(mailSenderService.send(firstGroup)).thenThrow(new MailAuthenticationException("login failed"));

        final MailOutboxSendResult result = sut.sendDue(20);

        assertThat(result).isEqualTo(new MailOutboxSendResult(5, true));
        verify(mailSenderService).send(any());
        verify(mailOutboxRepository).rescheduleFailed(firstIds, NOW, RETRY_AT);
        verify(mailOutboxRepository).findDueIds(any(), any());
        verify(mailOutboxRepository).reschedule(any(), any());
    }

    @Test
    void sendsNoMoreThanMaxMailsOverAllGroups() {
        final List<Long> firstIds = ids(1, 5);
        final List<Long> secondIds = ids(6, 7);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(firstIds);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(2))).thenReturn(secondIds);
        when(mailOutboxRepository.findByIdInOrderByIdAsc(firstIds)).thenReturn(mails(firstIds));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(secondIds)).thenReturn(mails(secondIds));
        when(mailSenderService.send(any())).thenReturn(new MailSenderResult(Map.of(), false));

        final MailOutboxSendResult result = sut.sendDue(7);

        assertThat(result).isEqualTo(new MailOutboxSendResult(7, false));
        verify(mailOutboxRepository, times(2)).findDueIds(any(), any());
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
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L, 2L))).thenReturn(List.of(rejected, accepted));
        when(mailSenderService.send(List.of(rejected, accepted))).thenReturn(rejected(rejected));

        final MailOutboxSendResult result = sut.sendDue(5);

        assertThat(result).isEqualTo(new MailOutboxSendResult(2, false));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(2L));
        verify(mailOutboxRepository).rescheduleFailed(List.of(1L), NOW, RETRY_AT);
    }

    @Test
    void givesUpOnRejectedMailFailingForMoreThan24Hours() {
        final MailOutboxEntity old = failingMail(1L, NOW.minus(Duration.ofHours(24)).minusSeconds(1));
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(old));
        when(mailSenderService.send(List.of(old))).thenReturn(rejected(old));

        final MailOutboxSendResult result = sut.sendDue(5);

        assertThat(result).isEqualTo(new MailOutboxSendResult(1, false));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(1L));
        verify(mailOutboxRepository).rescheduleFailed(List.of(), NOW, RETRY_AT);
    }

    @Test
    void retriesRejectedMailFailingFor24HoursExactly() {
        final MailOutboxEntity mail = failingMail(1L, NOW.minus(Duration.ofHours(24)));
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(mail));
        when(mailSenderService.send(List.of(mail))).thenReturn(rejected(mail));

        sut.sendDue(5);

        verify(mailOutboxRepository).rescheduleFailed(List.of(1L), NOW, RETRY_AT);
        verify(mailOutboxRepository, never()).deleteAllWithIds(List.of(1L));
    }

    @Test
    void retriesOldMailThatFailsForTheFirstTime() {
        final MailOutboxEntity mail = mail(1L, NOW.minus(Duration.ofDays(3)));
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(mail));
        when(mailSenderService.send(List.of(mail))).thenReturn(rejected(mail));

        sut.sendDue(5);

        verify(mailOutboxRepository).deleteAllWithIds(List.of());
        verify(mailOutboxRepository).rescheduleFailed(List.of(1L), NOW, RETRY_AT);
    }

    @Test
    void stopsRunThatTakesTooLongAndLeavesTheOtherMailsDue() {
        final AtomicReference<Instant> now = new AtomicReference<>(NOW);
        final Clock clock = mock(Clock.class);
        when(clock.instant()).thenAnswer(_ -> now.get());
        sut = new MailOutboxSender(mailOutboxRepository, mailSenderService, clock);

        final List<Long> firstIds = ids(1, 5);
        final List<MailOutboxEntity> firstGroup = mails(firstIds);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(firstIds);
        when(mailOutboxRepository.findByIdInOrderByIdAsc(firstIds)).thenReturn(firstGroup);
        when(mailSenderService.send(firstGroup)).thenAnswer(_ -> {
            now.set(NOW.plus(Duration.ofMinutes(15)));
            return new MailSenderResult(Map.of(), false);
        });

        final MailOutboxSendResult result = sut.sendDue(20);

        assertThat(result).isEqualTo(new MailOutboxSendResult(5, false));
        verify(mailSenderService).send(any());
        verify(mailOutboxRepository).findDueIds(any(), any());
    }

    @Test
    void retriesTheUnsentMailsAndReportsFailureWhenTheConnectionFails() {
        final MailOutboxEntity sent = mail(1L, NOW);
        final MailOutboxEntity unsent = mail(2L, NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L, 2L))).thenReturn(List.of(sent, unsent));
        when(mailSenderService.send(List.of(sent, unsent))).thenReturn(new MailSenderResult(Map.of(unsent, new MessagingException("connection refused")), true));

        final MailOutboxSendResult result = sut.sendDue(5);

        assertThat(result).isEqualTo(new MailOutboxSendResult(2, true));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(1L));
        verify(mailOutboxRepository).rescheduleFailed(List.of(2L), NOW, RETRY_AT);
    }

    @Test
    void retriesAllMailsAndReportsFailureWhenNothingIsKnownAboutTheSentMails() {
        final MailOutboxEntity mail = mail(1L, NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(List.of(1L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(mail));
        when(mailSenderService.send(any())).thenThrow(new MailAuthenticationException("login failed"));

        final MailOutboxSendResult result = sut.sendDue(5);

        assertThat(result).isEqualTo(new MailOutboxSendResult(1, true));
        verify(mailOutboxRepository).rescheduleFailed(List.of(1L), NOW, RETRY_AT);
    }

    @Test
    void skipsMailDeletedMeanwhile() {
        final MailOutboxEntity remaining = mail(2L, NOW);
        when(mailOutboxRepository.findDueIds(NOW, Limit.of(5))).thenReturn(List.of(1L, 2L));
        when(mailOutboxRepository.findByIdInOrderByIdAsc(List.of(1L, 2L))).thenReturn(List.of(remaining));
        when(mailSenderService.send(List.of(remaining))).thenReturn(new MailSenderResult(Map.of(), false));

        final MailOutboxSendResult result = sut.sendDue(5);

        assertThat(result).isEqualTo(new MailOutboxSendResult(1, false));
        verify(mailOutboxRepository).deleteAllWithIds(List.of(2L));
    }

    private static List<Long> ids(long first, long last) {
        return LongStream.rangeClosed(first, last).boxed().toList();
    }

    private static List<MailOutboxEntity> mails(List<Long> ids) {
        return ids.stream().map(id -> mail(id, NOW)).toList();
    }

    private static MailSenderResult rejected(MailOutboxEntity mail) {
        return new MailSenderResult(Map.of(mail, new MessagingException("550 mailbox unavailable")), false);
    }

    private static MailOutboxEntity failingMail(Long id, Instant firstFailedAt) {
        final MailOutboxEntity mail = mail(id, firstFailedAt);
        ReflectionTestUtils.setField(mail, "firstFailedAt", firstFailedAt);
        return mail;
    }

    private static MailOutboxEntity mail(Long id, Instant createdAt) {
        final MailOutboxEntity mail = new MailOutboxEntity("from@example.org", "replyTo@example.org", "hans@dampf.com", "subject", "text", List.of(), createdAt);
        ReflectionTestUtils.setField(mail, "id", id);
        return mail;
    }
}
