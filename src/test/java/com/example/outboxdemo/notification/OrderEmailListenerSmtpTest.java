package com.example.outboxdemo.notification;

import com.example.outboxdemo.AbstractIntegrationTest;
import com.example.outboxdemo.events.StockReserved;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The listener's method is called directly; the email travels over real SMTP to Mailpit (Testcontainers).
 * {@code @ApplicationModuleListener} is asynchronous even when called directly through the Spring proxy,
 * so the test waits for the email instead of asserting immediately.
 */
class OrderEmailListenerSmtpTest extends AbstractIntegrationTest {

    @Autowired OrderEmailListener listener;

    @Test
    void theEmailArrivesAtTheSmtpServer() {
        var orderId = UUID.randomUUID();

        listener.on( new StockReserved( orderId, "grace@example.com" ) );

        await().atMost( Duration.ofSeconds( 10 ) ).untilAsserted( () ->
                assertThat( emailSubjectsFor( "grace@example.com" ) ).containsExactly( "Your order " + orderId + " is confirmed" ) );
    }

}
