package com.example.outboxdemo.inventory.adapter.in.messaging;

import com.example.outboxdemo.outbox.configuration.OutboxMessagingConfiguration;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.context.annotation.Bean;

/** The inventory module's RabbitMQ side (queue, binding, listener): only when a RabbitTemplate bean exists. */
@AutoConfiguration( after = RabbitAutoConfiguration.class )
@ConditionalOnBean( RabbitTemplate.class )
public class InventoryRabbitAutoConfiguration {

    @Bean
    Declarables inventoryTopology() {
        var queue = OutboxMessagingConfiguration.consumerQueue( OrderPlacedListener.QUEUE );
        return new Declarables( queue,
                BindingBuilder.bind( queue ).to( OutboxMessagingConfiguration.eventsExchange() ).with( "order.placed" ) );
    }

    @Bean
    OrderPlacedListener orderPlacedListener( OrderPlacedHandler handler ) {
        return new OrderPlacedListener( handler );
    }

}
