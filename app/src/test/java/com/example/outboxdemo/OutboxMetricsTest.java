package com.example.outboxdemo;

import com.example.outboxdemo.order.OrderLine;
import com.example.outboxdemo.order.OrderManagement;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;

/**
 * LESSON 6: observability. A failing listener does not make requests fail, so the backlog is exposed as
 * metrics: it grows while the mail server is down and drains when it returns.
 */
class OutboxMetricsTest extends AbstractIntegrationTest {

    @Autowired OrderManagement orders;
    @Autowired MeterRegistry meters;
    @Autowired IncompleteEventPublications incomplete;
    @MockitoSpyBean JavaMailSender mailSender;

    @Test
    void theBacklogGrowsWhileDeliveryFailsAndDrainsWhenItRecovers() {
        Mockito.doThrow( new MailSendException( "SMTP server is down" ) ).when( mailSender ).send( any( SimpleMailMessage.class ) );
        orders.place( "ivan@example.com", List.of( new OrderLine( "BOOK-1", 1 ) ) );

        // Two notification deliveries (received, confirmed) are stuck, and the oldest one is visibly aging.
        await().atMost( Duration.ofSeconds( 20 ) ).untilAsserted( () -> {
            assertThat( pending() ).isEqualTo( 2.0 );
            assertThat( oldestAgeSeconds() ).isPositive();
        } );

        Mockito.reset( mailSender );
        incomplete.resubmitIncompletePublications( publication -> true );

        await().atMost( Duration.ofSeconds( 20 ) ).untilAsserted( () -> {
            assertThat( pending() ).isZero();
            assertThat( oldestAgeSeconds() ).isZero();
        } );
    }

    private double pending() {
        return meters.get( "outbox.messages.pending" ).gauge().value();
    }

    private double oldestAgeSeconds() {
        return meters.get( "outbox.oldest.pending.age" ).gauge().value();
    }

}
