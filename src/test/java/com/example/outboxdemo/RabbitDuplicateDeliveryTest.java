package com.example.outboxdemo;

import com.example.outboxdemo.outbox.configuration.OutboxMessagingConfiguration;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;

/** The RabbitMQ transport: the same duplicate arrives from the broker. */
@ActiveProfiles( "rabbitmq" )
@Import( RabbitContainerConfiguration.class )
class RabbitDuplicateDeliveryTest extends AbstractDuplicateDeliveryTest {

    @Autowired RabbitTemplate rabbitTemplate;

    @Override
    void deliver( String messageId, String eventType, String payload ) {
        // Simulates the relay crashing after the broker confirmed but before it marked the row published:
        // the very same outbox message is sent again.
        rabbitTemplate.send( OutboxMessagingConfiguration.EVENTS_EXCHANGE, eventType, MessageBuilder
                .withBody( payload.getBytes( StandardCharsets.UTF_8 ) ).setContentType( MessageProperties.CONTENT_TYPE_JSON )
                .setMessageId( messageId ).setType( eventType ).build() );
    }

}
