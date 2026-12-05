package com.example.outboxdemo.outbox.adapter.out.messaging;

import com.example.outboxdemo.AbstractIntegrationTest;
import com.example.outboxdemo.RabbitContainerConfiguration;
import com.example.outboxdemo.outbox.application.domain.model.OutboxMessage;
import com.example.outboxdemo.outbox.application.port.out.PublishOutboxMessagesPort;
import com.example.outboxdemo.outbox.configuration.OutboxMessagingConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Adapter test against a real RabbitMQ (Testcontainers): what actually lands on the broker. */
@ActiveProfiles( "rabbitmq" )
@Import( RabbitContainerConfiguration.class )
class RabbitOutboxPublisherAdapterTest extends AbstractIntegrationTest {

    @Autowired PublishOutboxMessagesPort adapter; // with the rabbitmq profile this is the RabbitMQ adapter
    @Autowired RabbitTemplate rabbitTemplate;
    @Autowired RabbitAdmin rabbitAdmin;

    @Test
    void publishesEachMessageToTheEventsExchangeWithItsEventTypeAsRoutingKey() {
        // A private, uniquely-keyed queue so the app's own consumers never see this message.
        var queue = new Queue( "adapter-test." + UUID.randomUUID(), true, false, true );
        rabbitAdmin.declareQueue( queue );
        rabbitAdmin.declareBinding( BindingBuilder.bind( queue )
                .to( new TopicExchange( OutboxMessagingConfiguration.EVENTS_EXCHANGE ) ).with( "adapter.test.event" ) );

        var outbox = new OutboxMessage( UUID.randomUUID(), "thing", "1", "adapter.test.event", "{\"hello\":\"world\"}" );
        adapter.publish( List.of( outbox ) );

        var received = rabbitTemplate.receive( queue.getName(), 5_000 );
        assertThat( received ).isNotNull();
        assertThat( new String( received.getBody(), StandardCharsets.UTF_8 ) ).isEqualTo( "{\"hello\":\"world\"}" );
        // The outbox row id travels as the message id: it is the consumers' idempotency key.
        assertThat( received.getMessageProperties().getMessageId() ).isEqualTo( outbox.id().toString() );
        assertThat( received.getMessageProperties().getType() ).isEqualTo( "adapter.test.event" );
        assertThat( received.getMessageProperties().getContentType() ).isEqualTo( "application/json" );
    }

}
