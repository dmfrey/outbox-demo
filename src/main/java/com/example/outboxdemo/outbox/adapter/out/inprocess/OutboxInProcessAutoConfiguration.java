package com.example.outboxdemo.outbox.adapter.out.inprocess;

import com.example.outboxdemo.outbox.adapter.out.messaging.OutboxRabbitAutoConfiguration;
import com.example.outboxdemo.outbox.application.port.out.PublishOutboxMessagesPort;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;

/**
 * The fallback publisher: used whenever no other {@link PublishOutboxMessagesPort} exists, i.e. when the
 * RabbitMQ adapter did not switch itself on. Ordered AFTER {@link OutboxRabbitAutoConfiguration} so that
 * {@code @ConditionalOnMissingBean} sees its decision.
 */
@AutoConfiguration( after = OutboxRabbitAutoConfiguration.class )
@ConditionalOnMissingBean( PublishOutboxMessagesPort.class )
public class OutboxInProcessAutoConfiguration {

    @Bean
    PublishOutboxMessagesPort springEventOutboxPublisher( ApplicationEventPublisher events ) {
        return new SpringEventOutboxPublisherAdapter( events );
    }

}
