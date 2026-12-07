package com.example.outboxdemo.outbox.adapter.in.scheduling;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/** The input adapter: passes the configured batch size on, and never lets a failure stop the timer. */
class OutboxRelaySchedulerTest {

    @Test
    void callsTheUseCaseWithTheConfiguredBatchSize() {
        var batchSizes = new ArrayList<Integer>();

        new OutboxRelayScheduler( command -> {
            batchSizes.add( command.batchSize() );
            return 3;
        }, 25 ).relayPendingMessages();

        assertThat( batchSizes ).containsExactly( 25 );
    }

    @Test
    void aFailingRelayIsLoggedNotThrown() {
        var scheduler = new OutboxRelayScheduler( command -> {
            throw new IllegalStateException( "broker down" );
        }, 25 );

        // A scheduled task that throws is not scheduled again: the next tick must still happen.
        assertThatCode( scheduler::relayPendingMessages ).doesNotThrowAnyException();
    }

}
