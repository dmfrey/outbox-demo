package com.example.outboxdemo.order.adapter.in.messaging;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** RabbitMQ transport: closes the loop - the order module learns the outcome of the stock reservation. */
class InventoryResultListener {

    static final String QUEUE = "order.stock-results";

    private final StockResultHandler handler;

    InventoryResultListener( StockResultHandler handler ) {
        this.handler = handler;
    }

    @RabbitListener( queues = QUEUE )
    void onStockResult( Message message ) {
        var properties = message.getMessageProperties();
        handler.handle( UUID.fromString( properties.getMessageId() ), properties.getType(),
                new String( message.getBody(), StandardCharsets.UTF_8 ) );
    }

}
