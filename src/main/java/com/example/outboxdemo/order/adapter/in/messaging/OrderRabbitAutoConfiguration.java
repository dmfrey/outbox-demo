package com.example.outboxdemo.order.adapter.in.messaging;

import com.example.outboxdemo.outbox.configuration.OutboxMessagingConfiguration;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.context.annotation.Bean;

/** The order module's RabbitMQ side (queue, binding, listener): only when a RabbitTemplate bean exists. */
@AutoConfiguration( after = RabbitAutoConfiguration.class )
@ConditionalOnBean( RabbitTemplate.class )
public class OrderRabbitAutoConfiguration {

    @Bean
    Declarables orderTopology() {
        var queue = OutboxMessagingConfiguration.consumerQueue( InventoryResultListener.QUEUE );
        var exchange = OutboxMessagingConfiguration.eventsExchange();
        return new Declarables( queue,
                BindingBuilder.bind( queue ).to( exchange ).with( "inventory.stock-reserved" ),
                BindingBuilder.bind( queue ).to( exchange ).with( "inventory.stock-rejected" ) );
    }

    @Bean
    InventoryResultListener inventoryResultListener( StockResultHandler handler ) {
        return new InventoryResultListener( handler );
    }

}
