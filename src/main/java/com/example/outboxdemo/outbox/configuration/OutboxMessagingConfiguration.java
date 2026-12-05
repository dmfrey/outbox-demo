package com.example.outboxdemo.outbox.configuration;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.amqp.core.TopicExchange;

@Configuration( proxyBeanMethods = false )
@EnableScheduling
public class OutboxMessagingConfiguration {

    /** All domain events go to this topic exchange; the routing key is the event type. */
    public static final String EVENTS_EXCHANGE = "domain.events";
    public static final String DEAD_LETTER_EXCHANGE = "domain.events.dlx";
    public static final String DEAD_LETTER_QUEUE = "domain.events.dead-letters";

    /** Helper for consumer modules: a durable queue that dead-letters rejected messages. */
    public static Queue consumerQueue( String name ) {
        return QueueBuilder.durable( name ).deadLetterExchange( DEAD_LETTER_EXCHANGE ).build();
    }

    public static TopicExchange eventsExchange() {
        return new TopicExchange( EVENTS_EXCHANGE );
    }

}
