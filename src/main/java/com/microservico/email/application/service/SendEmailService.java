package com.microservico.email.application.service;

import com.microservico.email.application.exception.EmailDeliveryException;
import com.microservico.email.application.exception.EmailMessageIdConflictException;
import com.microservico.email.application.exception.EmailProcessingInProgressException;
import com.microservico.email.application.port.in.SendEmailCommand;
import com.microservico.email.application.port.in.SendEmailUseCase;
import com.microservico.email.application.port.out.EmailDeliveryGateway;
import com.microservico.email.application.port.out.EmailRepository;
import com.microservico.email.domain.model.Email;
import com.microservico.email.domain.model.EmailStatus;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.Duration;
import java.util.Objects;

public class SendEmailService implements SendEmailUseCase {

    private final EmailDeliveryGateway deliveryGateway;
    private final EmailRepository emailRepository;
    private final Clock clock;
    private final Duration processingTimeout;

    public SendEmailService(EmailDeliveryGateway deliveryGateway, EmailRepository emailRepository, Clock clock,
                            Duration processingTimeout) {
        this.deliveryGateway = deliveryGateway;
        this.emailRepository = emailRepository;
        this.clock = clock;
        this.processingTimeout = processingTimeout;
    }

    @Override
    public Email execute(SendEmailCommand command) {
        var existing = emailRepository.findByMessageId(command.messageId());
        Email email;
        var processedAt = LocalDateTime.now(clock);
        if (existing.isPresent()) {
            email = existing.get();
            ensureSamePayload(email, command);
            var claim = claimExisting(email, command.messageId(), processedAt);
            if (claim.isEmpty()) return email;
            email = claim.get();
        } else {
            var newEmail = Email.create(
                    command.messageId(), command.ownerRef(), command.from(), command.to(),
                    command.subject(), command.body()
            );
            newEmail.markAsProcessing(processedAt);
            var inserted = emailRepository.saveIfAbsent(newEmail);
            if (inserted.isPresent()) {
                email = inserted.get();
            } else {
                var raced = emailRepository.findByMessageId(command.messageId())
                        .orElseThrow(() -> new IllegalStateException("Could not reserve email messageId"));
                ensureSamePayload(raced, command);
                var claim = claimExisting(raced, command.messageId(), processedAt);
                if (claim.isEmpty()) return raced;
                email = claim.get();
            }
        }
        try {
            deliveryGateway.send(email);
            email.markAsSent(LocalDateTime.now(clock));
        } catch (EmailDeliveryException exception) {
            email.markAsError(processedAt);
            emailRepository.save(email);
            throw exception;
        }

        return emailRepository.save(email);
    }

    private void ensureSamePayload(Email email, SendEmailCommand command) {
        if (!Objects.equals(email.getOwnerRef(), command.ownerRef())
                || !Objects.equals(email.getFrom(), command.from())
                || !Objects.equals(email.getTo(), command.to())
                || !Objects.equals(email.getSubject(), command.subject())
                || !Objects.equals(email.getBody(), command.body())) {
            throw new EmailMessageIdConflictException(command.messageId());
        }
    }

    private java.util.Optional<Email> claimExisting(Email email, java.util.UUID messageId, LocalDateTime now) {
        if (email.getStatus() == EmailStatus.SENT) return java.util.Optional.empty();
        if (email.getStatus() == EmailStatus.PROCESSING) {
            var staleBefore = now.minus(processingTimeout);
            if (email.getSentAt() == null || email.getSentAt().isAfter(staleBefore)
                    || !emailRepository.claimStaleProcessing(messageId, staleBefore, now)) {
                throw new EmailProcessingInProgressException();
            }
        } else if (!emailRepository.claimRetry(messageId, now)) {
            throw new EmailProcessingInProgressException();
        }
        email.markAsProcessing(now);
        return java.util.Optional.of(email);
    }
}
