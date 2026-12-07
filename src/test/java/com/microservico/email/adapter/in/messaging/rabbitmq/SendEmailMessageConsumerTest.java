package com.microservico.email.adapter.in.messaging.rabbitmq;

import com.microservico.email.application.exception.EmailProcessingInProgressException;
import com.microservico.email.application.exception.EmailMessageIdConflictException;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SendEmailMessageConsumerTest {

    @Test
    void defersMessageWhenAnotherAttemptIsProcessingTheSameId() {
        var payload = ("{\"messageId\":\"f47ac10b-58cc-4372-a567-0e02b2c3d479\","
                + "\"ownerRef\":\"event-123\",\"from\":\"sender@example.com\","
                + "\"to\":\"recipient@example.com\",\"subject\":\"Subject\","
                + "\"body\":\"<p>Body</p>\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var recordingRabbitTemplate = new RecordingRabbitTemplate();

        try (var validatorFactory = Validation.buildDefaultValidatorFactory()) {
            var consumer = new SendEmailMessageConsumer(
                    JsonMapper.builder().build(),
                    validatorFactory.getValidator(),
                    command -> { throw new EmailProcessingInProgressException(); },
                    recordingRabbitTemplate,
                    "email.send.processing-retry.queue"
            );

            consumer.consume(payload);
        }

        assertEquals("", recordingRabbitTemplate.exchange);
        assertEquals("email.send.processing-retry.queue", recordingRabbitTemplate.routingKey);
        assertArrayEquals(payload, (byte[]) recordingRabbitTemplate.message);
    }

    @Test
    void rejectsConflictingMessageIdWithoutSchedulingAnotherAttempt() {
        var payload = ("{\"messageId\":\"f47ac10b-58cc-4372-a567-0e02b2c3d479\","
                + "\"ownerRef\":\"event-123\",\"from\":\"sender@example.com\","
                + "\"to\":\"recipient@example.com\",\"subject\":\"Subject\","
                + "\"body\":\"<p>Body</p>\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var recordingRabbitTemplate = new RecordingRabbitTemplate();

        try (var validatorFactory = Validation.buildDefaultValidatorFactory()) {
            var consumer = new SendEmailMessageConsumer(
                    JsonMapper.builder().build(),
                    validatorFactory.getValidator(),
                    command -> { throw new EmailMessageIdConflictException(command.messageId()); },
                    recordingRabbitTemplate,
                    "email.send.processing-retry.queue"
            );

            assertThrows(AmqpRejectAndDontRequeueException.class, () -> consumer.consume(payload));
        }

        assertNull(recordingRabbitTemplate.message);
    }

    private static final class RecordingRabbitTemplate extends RabbitTemplate {
        private String exchange;
        private String routingKey;
        private Object message;

        @Override
        public void convertAndSend(String exchange, String routingKey, Object message, CorrelationData correlationData) {
            this.exchange = exchange;
            this.routingKey = routingKey;
            this.message = message;
            correlationData.getFuture().complete(new CorrelationData.Confirm(true, null));
        }
    }
}
