package com.example.outboxdemo.inventory.adapter.in.messaging;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** RabbitMQ transport for OrderPlaced. */
class OrderPlacedListener {

    static final String QUEUE = "inventory.order-placed";

    private final OrderPlacedHandler handler;

    OrderPlacedListener( OrderPlacedHandler handler ) {
        this.handler = handler;
    }

    @RabbitListener( queues = QUEUE )
    void onOrderPlaced( Message message ) {
        handler.handle( UUID.fromString( message.getMessageProperties().getMessageId() ),
                new String( message.getBody(), StandardCharsets.UTF_8 ) );
    }

}
