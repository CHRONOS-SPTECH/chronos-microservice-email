package com.microservico.email.application.exception;

import java.util.UUID;

public class EmailMessageIdConflictException extends RuntimeException {

    public EmailMessageIdConflictException(UUID messageId) {
        super("Email messageId was reused with different content: " + messageId);
    }
}
