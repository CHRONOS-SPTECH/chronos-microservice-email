package com.microservico.email.application.service;

import com.microservico.email.application.exception.EmailDeliveryException;
import com.microservico.email.application.exception.EmailMessageIdConflictException;
import com.microservico.email.application.port.in.SendEmailCommand;
import com.microservico.email.application.port.out.EmailRepository;
import com.microservico.email.domain.model.Email;
import com.microservico.email.domain.model.EmailStatus;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SendEmailServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-16T12:00:00Z"), ZoneOffset.UTC);
    private static final Duration PROCESSING_TIMEOUT = Duration.ofMinutes(2);

    @Test
    void marksEmailAsSentWhenGatewayDeliversIt() {
        var repository = new InMemoryEmailRepository();
        var persistedEmail = new AtomicReference<Email>();
        var command = command();
        var service = new SendEmailService(email -> { }, repository, CLOCK, PROCESSING_TIMEOUT);

        var result = service.execute(command);

        assertEquals(EmailStatus.SENT, result.getStatus());
        assertEquals(LocalDateTime.of(2026, 9, 16, 12, 0), result.getSentAt());
        persistedEmail.set(repository.findByMessageId(command.messageId()).orElseThrow());
        assertEquals(EmailStatus.SENT, persistedEmail.get().getStatus());
    }

    @Test
    void recordsTimeAfterSuccessfulDelivery() {
        var repository = new InMemoryEmailRepository();
        var currentTime = new AtomicReference<>(Instant.parse("2026-09-16T12:00:00Z"));
        var service = new SendEmailService(email -> currentTime.set(Instant.parse("2026-09-16T12:00:05Z")),
                repository, new MutableClock(currentTime), PROCESSING_TIMEOUT);

        var result = service.execute(command());

        assertEquals(LocalDateTime.of(2026, 9, 16, 12, 0, 5), result.getSentAt());
    }

    @Test
    void recordsFailureAndPropagatesItForBoundedRabbitRetry() {
        var repository = new InMemoryEmailRepository();
        var service = new SendEmailService(
                email -> { throw new EmailDeliveryException(new RuntimeException("SMTP unavailable")); },
                repository,
                CLOCK,
                PROCESSING_TIMEOUT
        );
        var command = command();

        assertThrows(EmailDeliveryException.class, () -> service.execute(command));

        var result = repository.findByMessageId(command.messageId()).orElseThrow();
        assertEquals(EmailStatus.ERROR, result.getStatus());
        assertEquals(LocalDateTime.of(2026, 9, 16, 12, 0), result.getSentAt());
    }

    @Test
    void duplicateMessageIdDoesNotSendTheEmailAgain() {
        var repository = new InMemoryEmailRepository();
        var sends = new java.util.concurrent.atomic.AtomicInteger();
        var service = new SendEmailService(email -> sends.incrementAndGet(), repository, CLOCK, PROCESSING_TIMEOUT);
        var command = command();

        service.execute(command);
        service.execute(command);

        assertEquals(1, sends.get());
    }

    @Test
    void rejectsMessageIdReusedWithDifferentContent() {
        var repository = new InMemoryEmailRepository();
        var sends = new java.util.concurrent.atomic.AtomicInteger();
        var service = new SendEmailService(email -> sends.incrementAndGet(), repository, CLOCK, PROCESSING_TIMEOUT);
        var original = command();
        var conflicting = new SendEmailCommand(
                original.messageId(), original.ownerRef(), original.from(), original.to(), original.subject(), "Different body");

        service.execute(original);

        assertThrows(EmailMessageIdConflictException.class, () -> service.execute(conflicting));
        assertEquals(1, sends.get());
        assertEquals(EmailStatus.SENT, repository.findByMessageId(original.messageId()).orElseThrow().getStatus());
    }

    @Test
    void retriesMessageAfterPersistedSmtpFailure() {
        var repository = new InMemoryEmailRepository();
        var sends = new java.util.concurrent.atomic.AtomicInteger();
        var service = new SendEmailService(email -> {
            if (sends.getAndIncrement() == 0) throw new EmailDeliveryException(new RuntimeException("temporary SMTP failure"));
        }, repository, CLOCK, PROCESSING_TIMEOUT);
        var command = command();

        assertThrows(EmailDeliveryException.class, () -> service.execute(command));
        var retried = service.execute(command);

        assertEquals(2, sends.get());
        assertEquals(EmailStatus.SENT, retried.getStatus());
    }

    private SendEmailCommand command() {
        return new SendEmailCommand(UUID.randomUUID(), "account-1", "from@example.com", "to@example.com", "Subject", "Body");
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> currentTime;

        private MutableClock(AtomicReference<Instant> currentTime) {
            this.currentTime = currentTime;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return currentTime.get();
        }
    }

    private static final class InMemoryEmailRepository implements EmailRepository {
        private final Map<UUID, Email> emails = new HashMap<>();

        @Override
        public Email save(Email email) {
            emails.put(email.getMessageId(), email);
            return email;
        }

        @Override
        public Optional<Email> saveIfAbsent(Email email) {
            var existing = emails.putIfAbsent(email.getMessageId(), email);
            return existing == null ? Optional.of(email) : Optional.empty();
        }

        @Override
        public Optional<Email> findByMessageId(UUID messageId) {
            return Optional.ofNullable(emails.get(messageId));
        }

        @Override
        public boolean claimRetry(UUID messageId, LocalDateTime claimedAt) {
            var email = emails.get(messageId);
            if (email == null || email.getStatus() != EmailStatus.ERROR) return false;
            email.markAsProcessing(claimedAt);
            return true;
        }

        @Override
        public boolean claimStaleProcessing(UUID messageId, LocalDateTime staleBefore, LocalDateTime claimedAt) {
            var email = emails.get(messageId);
            if (email == null || email.getStatus() != EmailStatus.PROCESSING || email.getSentAt() == null
                    || !email.getSentAt().isBefore(staleBefore)) return false;
            email.markAsProcessing(claimedAt);
            return true;
        }
    }
}
