package com.example.outboxdemo.order.adapter.in.messaging;

import com.example.outboxdemo.outbox.application.domain.model.OutboxMessageRelayed;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Set;

/** In-process transport: the same stock outcome, delivered as a Spring application event. */
@Component
class InventoryResultEventListener {

    private static final Set<String> TYPES = Set.of( "inventory.stock-reserved", "inventory.stock-rejected" );

    private final StockResultHandler handler;

    InventoryResultEventListener( StockResultHandler handler ) {
        this.handler = handler;
    }

    @EventListener
    void on( OutboxMessageRelayed relayed ) {
        var message = relayed.message();
        if ( TYPES.contains( message.eventType() ) ) {
            handler.handle( message.id(), message.eventType(), message.payload() );
        }
    }

}
