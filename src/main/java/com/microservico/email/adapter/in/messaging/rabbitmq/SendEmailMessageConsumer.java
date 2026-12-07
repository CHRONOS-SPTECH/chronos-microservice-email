package com.microservico.email.adapter.in.messaging.rabbitmq;

import com.microservico.email.adapter.messaging.rabbitmq.SendEmailMessage;
import com.microservico.email.application.exception.EmailMessageIdConflictException;
import com.microservico.email.application.exception.EmailProcessingInProgressException;
import com.microservico.email.application.port.in.SendEmailCommand;
import com.microservico.email.application.port.in.SendEmailUseCase;
import jakarta.validation.Validator;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
@ConditionalOnProperty(name = "app.rabbitmq.enabled", havingValue = "true")
public class SendEmailMessageConsumer {

    private static final Logger logger = LoggerFactory.getLogger(SendEmailMessageConsumer.class);

    private final JsonMapper jsonMapper;
    private final Validator validator;
    private final SendEmailUseCase sendEmailUseCase;
    private final RabbitTemplate rabbitTemplate;
    private final String processingRetryQueue;

    public SendEmailMessageConsumer(
            JsonMapper jsonMapper,
            Validator validator,
            SendEmailUseCase sendEmailUseCase,
            RabbitTemplate rabbitTemplate,
            @Value("${app.rabbitmq.processing-retry-queue}") String processingRetryQueue
    ) {
        this.jsonMapper = jsonMapper;
        this.validator = validator;
        this.sendEmailUseCase = sendEmailUseCase;
        this.rabbitTemplate = rabbitTemplate;
        this.processingRetryQueue = processingRetryQueue;
    }

    @RabbitListener(queues = "${app.rabbitmq.queue}")
    public void consume(byte[] payload) {
        final SendEmailMessage message;
        try {
            message = jsonMapper.readValue(new String(payload, StandardCharsets.UTF_8), SendEmailMessage.class);
        } catch (JacksonException exception) {
            throw new AmqpRejectAndDontRequeueException("Invalid email message JSON", exception);
        }

        if (message == null || !validator.validate(message).isEmpty()) {
            throw new AmqpRejectAndDontRequeueException("Email message failed validation");
        }

        logger.info("Processando solicitação de e-mail messageId={}", message.messageId());
        try {
            sendEmailUseCase.execute(new SendEmailCommand(
                    message.messageId(), message.ownerRef(), message.from(), message.to(), message.subject(), message.body()
            ));
        } catch (EmailMessageIdConflictException exception) {
            logger.warn("Rejeitando solicitação com conteúdo divergente para messageId={}", message.messageId());
            throw new AmqpRejectAndDontRequeueException("Email messageId conflicts with existing request", exception);
        } catch (EmailProcessingInProgressException exception) {
            deferUntilProcessingWindowExpires(payload, message.messageId().toString());
            logger.info("Solicitação adiada enquanto outra tentativa processa messageId={}", message.messageId());
            return;
        }
        logger.info("Solicitação de e-mail processada messageId={}", message.messageId());
    }

    private void deferUntilProcessingWindowExpires(byte[] payload, String messageId) {
        var correlationData = new CorrelationData(messageId);
        rabbitTemplate.convertAndSend("", processingRetryQueue, payload, correlationData);

        final CorrelationData.Confirm confirm;
        try {
            confirm = correlationData.getFuture().get(10, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AmqpException("Interrupted while confirming deferred email message", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new AmqpException("Could not confirm deferred email message", exception);
        }

        if (!confirm.ack() || correlationData.getReturned() != null) {
            throw new AmqpException("Broker did not accept deferred email message: " + confirm.reason());
        }
    }
}
