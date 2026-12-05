package com.example.outboxdemo.notification.adapter.in.messaging;

import com.example.outboxdemo.notification.application.port.in.SendOrderEmailUseCase;
import com.example.outboxdemo.notification.application.port.in.SendOrderEmailUseCase.Kind;
import com.example.outboxdemo.notification.application.port.in.SendOrderEmailUseCase.SendOrderEmailCommand;
import com.example.outboxdemo.outbox.inbox.InboxGuard;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

/**
 * Notification knows nothing about orders or inventory internals - it just reacts to events.
 * Note: if the SMTP call throws, the transaction in InboxGuard rolls back (the message is NOT
 * marked processed) and the message is retried - by the broker listener's retry (then dead-lettered) or,
 * in-process, by the relay's next poll.
 *
 * <p>Transport-neutral: shared by the RabbitMQ listener and the in-process listener.
 */
@Component
class OrderEventHandler {

    static final String CONSUMER = "notification.order-events";

    record EventMessage( UUID orderId, String customerEmail ) {
    }

    private final SendOrderEmailUseCase sendOrderEmailUseCase;
    private final InboxGuard inboxGuard;
    private final JsonMapper jsonMapper;

    OrderEventHandler( SendOrderEmailUseCase sendOrderEmailUseCase, InboxGuard inboxGuard, JsonMapper jsonMapper ) {
        this.sendOrderEmailUseCase = sendOrderEmailUseCase;
        this.inboxGuard = inboxGuard;
        this.jsonMapper = jsonMapper;
    }

    static boolean handles( String type ) {
        return "order.placed".equals( type ) || "inventory.stock-reserved".equals( type ) || "inventory.stock-rejected".equals( type );
    }

    void handle( UUID messageId, String type, String payload ) {
        var event = jsonMapper.readValue( payload, EventMessage.class );
        var kind = switch ( type ) {
            case "order.placed" -> Kind.RECEIVED;
            case "inventory.stock-reserved" -> Kind.CONFIRMED;
            case "inventory.stock-rejected" -> Kind.BACKORDERED;
            default -> throw new IllegalArgumentException( "Unexpected event type " + type );
        };

        inboxGuard.runOnce( CONSUMER, messageId,
                () -> sendOrderEmailUseCase.execute( new SendOrderEmailCommand( event.orderId(), event.customerEmail(), kind ) ) );
    }

}
