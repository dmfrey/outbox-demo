package com.example.outboxdemo.notification.adapter.in.messaging;

import com.example.outboxdemo.outbox.configuration.OutboxMessagingConfiguration;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.context.annotation.Bean;

/** The notification module's RabbitMQ side (queue, bindings, listener): only when a RabbitTemplate bean exists. */
@AutoConfiguration( after = RabbitAutoConfiguration.class )
@ConditionalOnBean( RabbitTemplate.class )
public class NotificationRabbitAutoConfiguration {

    @Bean
    Declarables notificationTopology() {
        var queue = OutboxMessagingConfiguration.consumerQueue( OrderEmailListener.QUEUE );
        var exchange = OutboxMessagingConfiguration.eventsExchange();
        return new Declarables( queue,
                BindingBuilder.bind( queue ).to( exchange ).with( "order.placed" ),
                BindingBuilder.bind( queue ).to( exchange ).with( "inventory.stock-reserved" ),
                BindingBuilder.bind( queue ).to( exchange ).with( "inventory.stock-rejected" ) );
    }

    @Bean
    OrderEmailListener orderEmailListener( OrderEventHandler handler ) {
        return new OrderEmailListener( handler );
    }

}
