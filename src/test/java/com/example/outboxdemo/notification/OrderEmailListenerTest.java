package com.example.outboxdemo.notification;

import com.example.outboxdemo.events.OrderPlaced;
import com.example.outboxdemo.events.StockRejected;
import com.example.outboxdemo.events.StockReserved;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderEmailListenerTest {

    private final List<SimpleMailMessage> sent = new ArrayList<>();
    private final OrderEmailListener listener = new OrderEmailListener( new JavaMailSenderImpl() {
        @Override
        public void send( SimpleMailMessage message ) {
            sent.add( message );
        }
    } );
    private final UUID orderId = UUID.randomUUID();

    @Test
    void acknowledgesAPlacedOrder() {
        listener.on( new OrderPlaced( orderId, "ada@example.com", List.of() ) );

        assertThat( sent ).singleElement().satisfies( mail -> {
            assertThat( mail.getTo() ).containsExactly( "ada@example.com" );
            assertThat( mail.getSubject() ).isEqualTo( "We received your order " + orderId );
        } );
    }

    @Test
    void confirmsWhenStockIsReserved() {
        listener.on( new StockReserved( orderId, "ada@example.com" ) );

        assertThat( sent ).singleElement().satisfies( mail ->
                assertThat( mail.getSubject() ).isEqualTo( "Your order " + orderId + " is confirmed" ) );
    }

    @Test
    void saysBackorderedWhenStockIsRejected() {
        listener.on( new StockRejected( orderId, "ada@example.com" ) );

        assertThat( sent ).singleElement().satisfies( mail ->
                assertThat( mail.getSubject() ).isEqualTo( "Your order " + orderId + " is backordered" ) );
    }

    @Test
    void theBodyEndsWithAThankYou() {
        listener.on( new StockReserved( orderId, "ada@example.com" ) );

        assertThat( sent.getFirst().getText() ).endsWith( "Thanks for shopping with us!" );
    }

}
