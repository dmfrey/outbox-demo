package com.example.outboxdemo;

import com.example.outboxdemo.order.OrderLine;
import com.example.outboxdemo.order.OrderManagement;
import com.example.outboxdemo.order.OrderStatus;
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
 * LESSON 4: what the outbox is FOR. The mail server is down when the events are published.
 *
 * <ol>
 *   <li>The business flow is unaffected: the order is placed and confirmed, stock is reserved.</li>
 *   <li>The notification listener fails, so its publications stay <em>incomplete</em> in
 *       {@code event_publication}: nothing is lost, nothing is retried yet.</li>
 *   <li>The mail server comes back and the incomplete publications are resubmitted - exactly what
 *       {@code spring.modulith.events.republish-outstanding-events-on-restart} does at startup.
 *       The emails go out and the rows complete.</li>
 * </ol>
 *
 * Delivery is at-least-once: had the first attempt half-succeeded, the retry could send a duplicate.
 */
class FailureAndRetryTest extends AbstractIntegrationTest {

    private static final String NOTIFICATION_LISTENER = "%InProcessNotificationListener%";

    @Autowired OrderManagement orders;
    @Autowired IncompleteEventPublications incomplete;
    /** The real mail sender, wrapped so a test can make it fail and then recover. */
    @MockitoSpyBean JavaMailSender mailSender;

    @Test
    void emailsAreDeliveredLateWhenTheMailServerComesBack() {
        // 1. The mail server is down.
        Mockito.doThrow( new MailSendException( "SMTP server is down" ) ).when( mailSender ).send( any( SimpleMailMessage.class ) );

        var order = orders.place( "grace@example.com", List.of( new OrderLine( "BOOK-1", 1 ) ) );

        // The business outcome does not depend on email.
        await().atMost( Duration.ofSeconds( 20 ) ).untilAsserted( () ->
                assertThat( orders.find( order.id() ).orElseThrow().status() ).isEqualTo( OrderStatus.CONFIRMED ) );

        // 2. The two notification deliveries (order received, order confirmed) failed and are still on record.
        await().atMost( Duration.ofSeconds( 20 ) ).untilAsserted( () ->
                assertThat( incompleteNotifications() ).isEqualTo( 2 ) );
        assertThat( emailSubjectsFor( "grace@example.com" ) ).isEmpty();

        // 3. The mail server is back; retry what is outstanding.
        Mockito.reset( mailSender );
        incomplete.resubmitIncompletePublications( publication -> true );

        await().atMost( Duration.ofSeconds( 20 ) ).untilAsserted( () ->
                assertThat( emailSubjectsFor( "grace@example.com" ) ).hasSize( 2 ) );
        await().atMost( Duration.ofSeconds( 20 ) ).untilAsserted( () ->
                assertThat( incompleteNotifications() ).isZero() );
    }

    private int incompleteNotifications() {
        return jdbc.sql( "SELECT count(*) FROM event_publication WHERE completion_date IS NULL AND listener_id LIKE ?" )
                .param( NOTIFICATION_LISTENER ).query( Integer.class ).single();
    }

}
