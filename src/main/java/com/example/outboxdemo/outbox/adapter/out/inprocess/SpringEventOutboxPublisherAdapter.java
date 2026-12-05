package com.example.outboxdemo.outbox.adapter.out.inprocess;

import com.example.outboxdemo.outbox.application.domain.model.OutboxMessage;
import com.example.outboxdemo.outbox.application.domain.model.OutboxMessageRelayed;
import com.example.outboxdemo.outbox.application.port.out.PublishOutboxMessagesPort;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

/**
 * The default transport: no broker, just Spring's {@link ApplicationEventPublisher}.
 *
 * <p>The relay calls this inside its own transaction and Spring delivers application events
 * synchronously, so the consumers run in that same transaction: if one throws, the whole batch rolls back
 * and is retried on the next poll (the inbox makes the retry safe). The trade-off against RabbitMQ: a
 * message that can never be processed blocks the relay instead of being dead-lettered.
 */
class SpringEventOutboxPublisherAdapter implements PublishOutboxMessagesPort {

    private final ApplicationEventPublisher events;

    SpringEventOutboxPublisherAdapter( ApplicationEventPublisher events ) {
        this.events = events;
    }

    @Override
    public void publish( List<OutboxMessage> messages ) {
        messages.forEach( message -> events.publishEvent( new OutboxMessageRelayed( message ) ) );
    }

}
