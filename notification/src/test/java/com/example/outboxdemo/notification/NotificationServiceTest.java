package com.example.outboxdemo.notification;

import com.example.outboxdemo.notification.OrderNotification.Kind;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationServiceTest {

    private final List<SimpleMailMessage> sent = new ArrayList<>();
    private final NotificationService service = new NotificationService( new JavaMailSenderImpl() {
        @Override
        public void send( SimpleMailMessage message ) {
            sent.add( message );
        }
    } );
    private final UUID orderId = UUID.randomUUID();

    @Test
    void eachKindHasItsOwnSubject() {
        service.send( new OrderNotification( orderId, "ada@example.com", Kind.RECEIVED ) );
        service.send( new OrderNotification( orderId, "ada@example.com", Kind.CONFIRMED ) );
        service.send( new OrderNotification( orderId, "ada@example.com", Kind.BACKORDERED ) );

        assertThat( sent ).extracting( SimpleMailMessage::getSubject ).containsExactly(
                "We received your order " + orderId,
                "Your order " + orderId + " is confirmed",
                "Your order " + orderId + " is backordered" );
    }

    @Test
    void sendsToTheRecipientWithAThankYouBody() {
        service.send( new OrderNotification( orderId, "ada@example.com", Kind.CONFIRMED ) );

        assertThat( sent ).singleElement().satisfies( mail -> {
            assertThat( mail.getTo() ).containsExactly( "ada@example.com" );
            assertThat( mail.getText() ).endsWith( "Thanks for shopping with us!" );
        } );
    }

}
