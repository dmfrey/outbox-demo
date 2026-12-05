package com.example.outboxdemo.outbox.adapter.out.persistence;

import com.example.outboxdemo.AbstractIntegrationTest;
import com.example.outboxdemo.outbox.application.domain.model.OutboxMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Adapter test against a real PostgreSQL (Testcontainers): the SQL, the JSONB column and
 * {@code FOR UPDATE SKIP LOCKED} can only be verified against the real database.
 *
 * <p>The scheduled relay is parked (1h poll interval) so it cannot publish the rows under test.
 */
@TestPropertySource( properties = "outbox.relay.poll-interval=1h" )
class OutboxJdbcAdapterTest extends AbstractIntegrationTest {

    @Autowired OutboxJdbcAdapter adapter;
    @Autowired PlatformTransactionManager transactionManager;

    private OutboxMessage message( String aggregateId ) {
        return new OutboxMessage( UUID.randomUUID(), "order", aggregateId, "order.placed", "{\"n\":\"" + aggregateId + "\"}" );
    }

    @Test
    void savedMessagesAreLoadedOldestFirst() {
        var first = message( "1" );
        var second = message( "2" );
        adapter.save( first );
        adapter.save( second );

        var pending = new TransactionTemplate( transactionManager ).execute( status -> adapter.loadPending( 10 ) );

        assertThat( pending ).extracting( OutboxMessage::id ).containsExactly( first.id(), second.id() );
        assertThat( pending.getFirst().eventType() ).isEqualTo( "order.placed" );
    }

    @Test
    void jsonPayloadSurvivesTheRoundTripThroughJsonb() {
        adapter.save( message( "1" ) );

        var pending = new TransactionTemplate( transactionManager ).execute( status -> adapter.loadPending( 10 ) );

        assertThat( jsonMapper.readTree( pending.getFirst().payload() ).path( "n" ).asString() ).isEqualTo( "1" );
    }

    @Test
    void loadPendingHonoursTheLimit() {
        for ( int i = 0; i < 5; i++ ) {
            adapter.save( message( "" + i ) );
        }

        var pending = new TransactionTemplate( transactionManager ).execute( status -> adapter.loadPending( 3 ) );

        assertThat( pending ).hasSize( 3 );
    }

    @Test
    void publishedMessagesAreNoLongerPending() {
        var published = message( "1" );
        var stillPending = message( "2" );
        adapter.save( published );
        adapter.save( stillPending );

        adapter.markPublished( List.of( published.id() ) );

        var pending = new TransactionTemplate( transactionManager ).execute( status -> adapter.loadPending( 10 ) );
        assertThat( pending ).extracting( OutboxMessage::id ).containsExactly( stillPending.id() );
    }

    @Test
    void rowsLockedByOneRelayAreSkippedByAnother() throws Exception {
        adapter.save( message( "1" ) );

        var locked = new CountDownLatch( 1 );
        var release = new CountDownLatch( 1 );
        try ( var executor = Executors.newSingleThreadExecutor() ) {
            // "Relay A": loads (and therefore locks) the pending row, then keeps its transaction open.
            var relayA = executor.submit( () -> new TransactionTemplate( transactionManager ).executeWithoutResult( status -> {
                assertThat( adapter.loadPending( 10 ) ).hasSize( 1 );
                locked.countDown();
                await( release );
            } ) );
            assertThat( locked.await( 10, TimeUnit.SECONDS ) ).isTrue();

            // "Relay B": must not wait for A and must not see the row A holds.
            var seenByB = new TransactionTemplate( transactionManager ).execute( status -> adapter.loadPending( 10 ) );
            assertThat( seenByB ).isEmpty();

            release.countDown();
            relayA.get( 10, TimeUnit.SECONDS );
        }
    }

    private static void await( CountDownLatch latch ) {
        try {
            latch.await( 10, TimeUnit.SECONDS );
        } catch ( InterruptedException e ) {
            Thread.currentThread().interrupt();
        }
    }

}
