package com.example.outboxdemo.notification.adapter.in.messaging;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** RabbitMQ transport for the notification module. */
class OrderEmailListener {

    static final String QUEUE = "notification.order-events";

    private final OrderEventHandler handler;

    OrderEmailListener( OrderEventHandler handler ) {
        this.handler = handler;
    }

    @RabbitListener( queues = QUEUE )
    void onEvent( Message message ) {
        var properties = message.getMessageProperties();
        handler.handle( UUID.fromString( properties.getMessageId() ), properties.getType(),
                new String( message.getBody(), StandardCharsets.UTF_8 ) );
    }

}
