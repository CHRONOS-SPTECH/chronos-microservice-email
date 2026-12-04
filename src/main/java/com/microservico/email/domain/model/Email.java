package com.microservico.email.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

public final class Email {

    private final Long id;
    private final UUID messageId;
    private final String ownerRef;
    private final String from;
    private final String to;
    private final String subject;
    private final String body;
    private LocalDateTime sentAt;
    private EmailStatus status;

    private Email(Long id, UUID messageId, String ownerRef, String from, String to, String subject, String body,
                  LocalDateTime sentAt, EmailStatus status) {
        this.id = id;
        this.messageId = messageId;
        this.ownerRef = ownerRef;
        this.from = from;
        this.to = to;
        this.subject = subject;
        this.body = body;
        this.sentAt = sentAt;
        this.status = status;
    }

    public static Email create(UUID messageId, String ownerRef, String from, String to, String subject, String body) {
        return new Email(null, messageId, ownerRef, from, to, subject, body, null, EmailStatus.PROCESSING);
    }

    public static Email reconstitute(Long id, UUID messageId, String ownerRef, String from, String to, String subject, String body,
                                     LocalDateTime sentAt, EmailStatus status) {
        return new Email(id, messageId, ownerRef, from, to, subject, body, sentAt, status);
    }

    public void markAsProcessing(LocalDateTime startedAt) {
        this.sentAt = startedAt;
        this.status = EmailStatus.PROCESSING;
    }

    public void markAsSent(LocalDateTime sentAt) {
        this.sentAt = sentAt;
        this.status = EmailStatus.SENT;
    }

    public void markAsError(LocalDateTime sentAt) {
        this.sentAt = sentAt;
        this.status = EmailStatus.ERROR;
    }

    public Long getId() { return id; }
    public UUID getMessageId() { return messageId; }
    public String getOwnerRef() { return ownerRef; }
    public String getFrom() { return from; }
    public String getTo() { return to; }
    public String getSubject() { return subject; }
    public String getBody() { return body; }
    public LocalDateTime getSentAt() { return sentAt; }
    public EmailStatus getStatus() { return status; }
}
