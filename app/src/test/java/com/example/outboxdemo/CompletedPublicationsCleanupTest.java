package com.example.outboxdemo;

import com.example.outboxdemo.order.OrderLine;
import com.example.outboxdemo.order.OrderManagement;
import com.example.outboxdemo.order.OrderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** LESSON 5: the outbox table needs housekeeping - completed rows are deleted after the retention period. */
class CompletedPublicationsCleanupTest extends AbstractIntegrationTest {

    @Autowired OrderManagement orders;
    @Autowired CompletedPublicationsCleanup cleanup;

    @Test
    void deletesCompletedPublicationsButKeepsRecentOnesWithinRetention() {
        var order = orders.place( "heidi@example.com", List.of( new OrderLine( "BOOK-1", 1 ) ) );
        await().atMost( Duration.ofSeconds( 20 ) ).untilAsserted( () -> {
            assertThat( orders.find( order.id() ).orElseThrow().status() ).isEqualTo( OrderStatus.CONFIRMED );
            assertThat( count( "completion_date IS NULL" ) ).isZero();
            assertThat( count( "completion_date IS NOT NULL" ) ).isPositive();
        } );

        // Within the retention period nothing is deleted...
        cleanup.purgeOlderThan( Duration.ofDays( 7 ) );
        assertThat( count( "completion_date IS NOT NULL" ) ).isPositive();

        // ...once the rows are older than it, they go.
        cleanup.purgeOlderThan( Duration.ZERO );
        assertThat( count( "completion_date IS NOT NULL" ) ).isZero();
    }

    private int count( String where ) {
        return jdbc.sql( "SELECT count(*) FROM event_publication WHERE " + where ).query( Integer.class ).single();
    }

}
