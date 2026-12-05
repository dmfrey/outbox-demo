package com.example.outboxdemo;

import com.example.outboxdemo.outbox.application.domain.model.OutboxMessage;
import com.example.outboxdemo.outbox.application.domain.model.OutboxMessageRelayed;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;

import java.util.UUID;

/** The in-process transport: the "delivery" is a Spring application event, exactly what the relay publishes. */
class InProcessDuplicateDeliveryTest extends AbstractDuplicateDeliveryTest {

    @Autowired ApplicationEventPublisher events;

    @Override
    void deliver( String messageId, String eventType, String payload ) {
        events.publishEvent( new OutboxMessageRelayed(
                new OutboxMessage( UUID.fromString( messageId ), "Order", "1", eventType, payload ) ) );
    }

}
