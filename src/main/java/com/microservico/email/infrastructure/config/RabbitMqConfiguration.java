package com.microservico.email.infrastructure.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
@ConditionalOnProperty(name = "app.rabbitmq.enabled", havingValue = "true")
public class RabbitMqConfiguration {

    @Bean
    DirectExchange emailExchange(@Value("${app.rabbitmq.exchange}") String name) {
        return new DirectExchange(name, true, false);
    }

    @Bean
    DirectExchange emailDeadLetterExchange(@Value("${app.rabbitmq.dead-letter-exchange}") String name) {
        return new DirectExchange(name, true, false);
    }

    @Bean
    Queue emailQueue(
            @Value("${app.rabbitmq.queue}") String queue,
            @Value("${app.rabbitmq.dead-letter-exchange}") String deadLetterExchange,
            @Value("${app.rabbitmq.dead-letter-routing-key}") String deadLetterRoutingKey
    ) {
        return QueueBuilder.durable(queue)
                .deadLetterExchange(deadLetterExchange)
                .deadLetterRoutingKey(deadLetterRoutingKey)
                .build();
    }

    @Bean
    Queue emailDeadLetterQueue(@Value("${app.rabbitmq.dead-letter-queue}") String queue) {
        return QueueBuilder.durable(queue).build();
    }

    @Bean
    Queue emailProcessingRetryQueue(
            @Value("${app.rabbitmq.processing-retry-queue}") String queue,
            @Value("${app.email.processing-timeout:2m}") Duration processingTimeout,
            @Value("${app.rabbitmq.exchange}") String exchange,
            @Value("${app.rabbitmq.routing-key}") String routingKey
    ) {
        return QueueBuilder.durable(queue)
                .withArgument("x-message-ttl", Math.toIntExact(processingTimeout.toMillis()))
                .deadLetterExchange(exchange)
                .deadLetterRoutingKey(routingKey)
                .build();
    }

    @Bean
    Binding emailBinding(
            @Qualifier("emailQueue") Queue emailQueue,
            @Qualifier("emailExchange") DirectExchange emailExchange,
            @Value("${app.rabbitmq.routing-key}") String routingKey
    ) {
        return BindingBuilder.bind(emailQueue).to(emailExchange).with(routingKey);
    }

    @Bean
    Binding emailDeadLetterBinding(
            @Qualifier("emailDeadLetterQueue") Queue emailDeadLetterQueue,
            @Qualifier("emailDeadLetterExchange") DirectExchange emailDeadLetterExchange,
            @Value("${app.rabbitmq.dead-letter-routing-key}") String routingKey
    ) {
        return BindingBuilder.bind(emailDeadLetterQueue).to(emailDeadLetterExchange).with(routingKey);
    }
}
