package com.microservico.email.infrastructure.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RabbitMqConfigurationTest {

    @Test
    void processingRetryQueueRoutesExpiredMessagesBackToTheMainQueue() {
        var queue = new RabbitMqConfiguration().emailProcessingRetryQueue(
                "email.send.processing-retry.queue", Duration.ofMinutes(2), "email.exchange", "email.send");

        assertEquals(120_000, queue.getArguments().get("x-message-ttl"));
        assertEquals("email.exchange", queue.getArguments().get("x-dead-letter-exchange"));
        assertEquals("email.send", queue.getArguments().get("x-dead-letter-routing-key"));
    }
}
