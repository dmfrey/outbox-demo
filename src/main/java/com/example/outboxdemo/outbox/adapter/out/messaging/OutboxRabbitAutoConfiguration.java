package com.example.outboxdemo.outbox.adapter.out.messaging;

import com.example.outboxdemo.outbox.application.port.out.PublishOutboxMessagesPort;
import com.example.outboxdemo.outbox.configuration.OutboxMessagingConfiguration;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * The RabbitMQ transport of the outbox - active ONLY when a {@link RabbitTemplate} bean exists.
 *
 * <p>It is an <em>auto-configuration</em> (registered in {@code META-INF/spring/...AutoConfiguration.imports})
 * ordered after Boot's Rabbit configuration, because {@code @ConditionalOnBean} is only reliable there: in a
 * plain scanned {@code @Configuration} it is evaluated before Boot has created the {@code RabbitTemplate}.
 */
@AutoConfiguration( after = RabbitAutoConfiguration.class )
@ConditionalOnBean( RabbitTemplate.class )
public class OutboxRabbitAutoConfiguration {

    @Bean
    PublishOutboxMessagesPort rabbitOutboxPublisher( RabbitTemplate rabbitTemplate ) {
        return new RabbitOutboxPublisherAdapter( rabbitTemplate );
    }

    @Bean
    Declarables outboxTopology() {
        var events = ExchangeBuilder.topicExchange( OutboxMessagingConfiguration.EVENTS_EXCHANGE ).durable( true ).build();
        var dlx = new FanoutExchange( OutboxMessagingConfiguration.DEAD_LETTER_EXCHANGE );
        var dlq = QueueBuilder.durable( OutboxMessagingConfiguration.DEAD_LETTER_QUEUE ).build();
        return new Declarables( events, dlx, dlq, BindingBuilder.bind( dlq ).to( dlx ) );
    }

}
