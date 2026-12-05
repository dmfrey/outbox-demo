package com.example.outboxdemo.outbox.inbox;

import com.example.outboxdemo.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The idempotent-consumer half of the pattern, against a real PostgreSQL primary key. */
class InboxGuardTest extends AbstractIntegrationTest {

    @Autowired InboxGuard inbox;

    private final UUID messageId = UUID.randomUUID();
    private final AtomicInteger runs = new AtomicInteger();

    @Test
    void runsTheWorkTheFirstTimeAndSkipsRedeliveries() {
        assertThat( inbox.runOnce( "consumer-a", messageId, runs::incrementAndGet ) ).isTrue();
        assertThat( inbox.runOnce( "consumer-a", messageId, runs::incrementAndGet ) ).isFalse();
        assertThat( inbox.runOnce( "consumer-a", messageId, runs::incrementAndGet ) ).isFalse();

        assertThat( runs ).hasValue( 1 );
    }

    @Test
    void eachConsumerTracksTheSameMessageIndependently() {
        assertThat( inbox.runOnce( "consumer-a", messageId, runs::incrementAndGet ) ).isTrue();
        assertThat( inbox.runOnce( "consumer-b", messageId, runs::incrementAndGet ) ).isTrue();

        assertThat( runs ).hasValue( 2 );
    }

    @Test
    void aFailureRollsTheInboxRecordBackSoTheRetryRunsTheWorkAgain() {
        assertThatThrownBy( () -> inbox.runOnce( "consumer-a", messageId, () -> {
            throw new IllegalStateException( "boom" );
        } ) ).isInstanceOf( IllegalStateException.class );

        assertThat( inbox.runOnce( "consumer-a", messageId, runs::incrementAndGet ) ).isTrue();
        assertThat( runs ).hasValue( 1 );
    }

}
