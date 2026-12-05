package com.example.outboxdemo.inventory.adapter.in.messaging;

import com.example.outboxdemo.inventory.application.port.in.ReserveStockUseCase;
import com.example.outboxdemo.inventory.application.port.in.ReserveStockUseCase.Line;
import com.example.outboxdemo.inventory.application.port.in.ReserveStockUseCase.ReserveStockCommand;
import com.example.outboxdemo.outbox.inbox.InboxGuard;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

/** Transport-neutral handling of OrderPlaced, shared by the RabbitMQ and the in-process listener. */
@Component
class OrderPlacedHandler {

    static final String CONSUMER = "inventory.order-placed";

    // Inventory's own, minimal view of the OrderPlaced event. It does NOT import the order
    // module's class: modules share a message contract, not code.
    record OrderPlacedMessage( UUID orderId, String customerEmail, List<LineMessage> lines ) {
    }

    record LineMessage( String sku, int quantity ) {
    }

    private final ReserveStockUseCase reserveStockUseCase;
    private final InboxGuard inboxGuard;
    private final JsonMapper jsonMapper;

    OrderPlacedHandler( ReserveStockUseCase reserveStockUseCase, InboxGuard inboxGuard, JsonMapper jsonMapper ) {
        this.reserveStockUseCase = reserveStockUseCase;
        this.inboxGuard = inboxGuard;
        this.jsonMapper = jsonMapper;
    }

    void handle( UUID messageId, String payload ) {
        var event = jsonMapper.readValue( payload, OrderPlacedMessage.class );
        var lines = event.lines().stream().map( l -> new Line( l.sku(), l.quantity() ) ).toList();

        inboxGuard.runOnce( CONSUMER, messageId,
                () -> reserveStockUseCase.execute( new ReserveStockCommand( event.orderId(), event.customerEmail(), lines ) ) );
    }

}
