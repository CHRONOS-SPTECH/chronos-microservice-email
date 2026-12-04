package com.microservico.email.application.port.in;

import java.util.UUID;

public record SendEmailCommand(
        UUID messageId,
        String ownerRef,
        String from,
        String to,
        String subject,
        String body
) {
}
