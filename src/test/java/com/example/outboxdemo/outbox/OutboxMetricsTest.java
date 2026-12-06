package com.example.outboxdemo.outbox;

import com.example.outboxdemo.AbstractIntegrationTest;
import com.example.outboxdemo.outbox.application.domain.model.OutboxMessage;
import com.example.outboxdemo.outbox.application.port.out.MarkOutboxMessagesPublishedPort;
import com.example.outboxdemo.outbox.application.port.out.SaveOutboxMessagePort;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LESSON 6: observability. The backlog is exposed as metrics, because a relay that has silently stopped looks
 * healthy from the outside. The scheduled relay is parked here so the test controls what is pending.
 */
@TestPropertySource( properties = "outbox.relay.poll-interval=1h" )
class OutboxMetricsTest extends AbstractIntegrationTest {

    @Autowired MeterRegistry meters;
    @Autowired SaveOutboxMessagePort save;
    @Autowired MarkOutboxMessagesPublishedPort markPublished;

    @Test
    void anEmptyOutboxReportsNoBacklog() {
        assertThat( pending() ).isZero();
        assertThat( oldestAgeSeconds() ).isZero();
    }

    @Test
    void pendingMessagesAreCountedAndTheOldestOneAges() {
        var first = message();
        save.save( first );
        save.save( message() );
        jdbc.sql( "UPDATE outbox_message SET created_at = now() - interval '5 minutes' WHERE id = :id" ).param( "id", first.id() ).update();

        assertThat( pending() ).isEqualTo( 2 );
        assertThat( oldestAgeSeconds() ).isBetween( 290.0, 400.0 );
    }

    @Test
    void publishedMessagesLeaveTheBacklog() {
        var message = message();
        save.save( message );
        markPublished.markPublished( List.of( message.id() ) );

        assertThat( pending() ).isZero();
        assertThat( oldestAgeSeconds() ).isZero();
    }

    private double pending() {
        return meters.get( "outbox.messages.pending" ).gauge().value();
    }

    private double oldestAgeSeconds() {
        return meters.get( "outbox.oldest.pending.age" ).gauge().value();
    }

    private static OutboxMessage message() {
        return new OutboxMessage( UUID.randomUUID(), "order", "1", "order.placed", "{}" );
    }

}
