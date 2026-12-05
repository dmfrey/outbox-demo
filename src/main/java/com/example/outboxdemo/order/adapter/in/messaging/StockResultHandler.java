package com.example.outboxdemo.order.adapter.in.messaging;

import com.example.outboxdemo.order.application.domain.model.OrderStatus;
import com.example.outboxdemo.order.application.port.in.UpdateOrderStatusUseCase;
import com.example.outboxdemo.order.application.port.in.UpdateOrderStatusUseCase.UpdateOrderStatusCommand;
import com.example.outboxdemo.outbox.inbox.InboxGuard;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

/**
 * Transport-neutral handling of the stock outcome: both the RabbitMQ listener and the in-process listener
 * hand their message to this class, so the behaviour is identical whichever transport is active.
 */
@Component
class StockResultHandler {

    static final String CONSUMER = "order.stock-results";

    // This module's own view of the event: it only declares the fields it needs.
    record StockResult( UUID orderId ) {
    }

    private final UpdateOrderStatusUseCase updateOrderStatusUseCase;
    private final InboxGuard inboxGuard;
    private final JsonMapper jsonMapper;

    StockResultHandler( UpdateOrderStatusUseCase updateOrderStatusUseCase, InboxGuard inboxGuard, JsonMapper jsonMapper ) {
        this.updateOrderStatusUseCase = updateOrderStatusUseCase;
        this.inboxGuard = inboxGuard;
        this.jsonMapper = jsonMapper;
    }

    void handle( UUID messageId, String type, String payload ) {
        var result = jsonMapper.readValue( payload, StockResult.class );
        var status = "inventory.stock-reserved".equals( type ) ? OrderStatus.CONFIRMED : OrderStatus.REJECTED;

        inboxGuard.runOnce( CONSUMER, messageId,
                () -> updateOrderStatusUseCase.execute( new UpdateOrderStatusCommand( result.orderId(), status ) ) );
    }

}
