package com.example.outboxdemo.notification.adapter.in.messaging;

import com.example.outboxdemo.outbox.application.domain.model.OutboxMessageRelayed;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** In-process transport for the notification module: Spring application events. */
@Component
class OrderEmailEventListener {

    private final OrderEventHandler handler;

    OrderEmailEventListener( OrderEventHandler handler ) {
        this.handler = handler;
    }

    @EventListener
    void on( OutboxMessageRelayed relayed ) {
        var message = relayed.message();
        if ( OrderEventHandler.handles( message.eventType() ) ) {
            handler.handle( message.id(), message.eventType(), message.payload() );
        }
    }

}
