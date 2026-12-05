package com.example.outboxdemo.notificationservice;

import com.example.outboxdemo.events.OrderPlaced;
import com.example.outboxdemo.events.StockRejected;
import com.example.outboxdemo.events.StockReserved;
import com.example.outboxdemo.notification.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test for the only new code the extracted service needed: the AMQP adapter. No broker is
 * involved - a {@link Message} is built by hand, exactly as RabbitMQ would hand it over.
 */
class AmqpEventListenerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final List<SimpleMailMessage> sent = new ArrayList<>();
    private final AmqpEventListener listener = new AmqpEventListener(
            new NotificationService( new JavaMailSenderImpl() {
                @Override
                public void send( SimpleMailMessage message ) {
                    sent.add( message );
                }
            } ),
            jsonMapper );
    private final UUID orderId = UUID.randomUUID();

    private Message message( String routingKey, Object event ) {
        var properties = new MessageProperties();
        properties.setReceivedRoutingKey( routingKey );
        return new Message( jsonMapper.writeValueAsString( event ).getBytes( StandardCharsets.UTF_8 ), properties );
    }

    @Test
    void orderPlacedSendsAReceivedEmail() {
        listener.on( message( OrderPlaced.ROUTING_KEY,
                new OrderPlaced( orderId, "ada@example.com", List.of( new OrderPlaced.Line( "BOOK-1", 1 ) ) ) ) );

        assertThat( sent ).singleElement().satisfies( mail -> {
            assertThat( mail.getTo() ).containsExactly( "ada@example.com" );
            assertThat( mail.getSubject() ).isEqualTo( "We received your order " + orderId );
        } );
    }

    @Test
    void stockReservedSendsAConfirmation() {
        listener.on( message( StockReserved.ROUTING_KEY, new StockReserved( orderId, "ada@example.com" ) ) );

        assertThat( sent ).singleElement().satisfies( mail ->
                assertThat( mail.getSubject() ).isEqualTo( "Your order " + orderId + " is confirmed" ) );
    }

    @Test
    void stockRejectedSendsABackorderNotice() {
        listener.on( message( StockRejected.ROUTING_KEY, new StockRejected( orderId, "ada@example.com" ) ) );

        assertThat( sent ).singleElement().satisfies( mail ->
                assertThat( mail.getSubject() ).isEqualTo( "Your order " + orderId + " is backordered" ) );
    }

    @Test
    void anUnknownRoutingKeyIsRejectedAndNothingIsSent() {
        assertThatThrownBy( () -> listener.on( message( "something.else", new StockReserved( orderId, "ada@example.com" ) ) ) )
                .isInstanceOf( IllegalArgumentException.class )
                .hasMessageContaining( "something.else" );

        assertThat( sent ).isEmpty();
    }

}
