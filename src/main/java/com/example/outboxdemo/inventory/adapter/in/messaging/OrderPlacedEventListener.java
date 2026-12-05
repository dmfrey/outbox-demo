package com.example.outboxdemo.inventory.adapter.in.messaging;

import com.example.outboxdemo.outbox.application.domain.model.OutboxMessageRelayed;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** In-process transport for OrderPlaced: a Spring application event. */
@Component
class OrderPlacedEventListener {

    private final OrderPlacedHandler handler;

    OrderPlacedEventListener( OrderPlacedHandler handler ) {
        this.handler = handler;
    }

    @EventListener
    void on( OutboxMessageRelayed relayed ) {
        var message = relayed.message();
        if ( "order.placed".equals( message.eventType() ) ) {
            handler.handle( message.id(), message.payload() );
        }
    }

}
