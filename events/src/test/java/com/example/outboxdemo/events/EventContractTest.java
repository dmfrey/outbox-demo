package com.example.outboxdemo.events;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * This library is published and consumed by other services, so its wire-level constants are a
 * public contract. Changing one of these values is a breaking change: this test makes that a
 * conscious decision rather than an accident. Runs with no framework at all.
 */
class EventContractTest {

    @Test
    void routingKeysAreStable() {
        assertThat( OrderPlaced.ROUTING_KEY ).isEqualTo( "order.placed" );
        assertThat( StockReserved.ROUTING_KEY ).isEqualTo( "inventory.stock-reserved" );
        assertThat( StockRejected.ROUTING_KEY ).isEqualTo( "inventory.stock-rejected" );
    }

    @Test
    void routingKeysAreUnique() {
        assertThat( List.of( OrderPlaced.ROUTING_KEY, StockReserved.ROUTING_KEY, StockRejected.ROUTING_KEY ) )
                .doesNotHaveDuplicates();
    }

    @Test
    void eventsAreValueObjects() {
        var id = java.util.UUID.randomUUID();

        assertThat( new StockReserved( id, "ada@example.com" ) ).isEqualTo( new StockReserved( id, "ada@example.com" ) );
        assertThat( new OrderPlaced( id, "ada@example.com", List.of( new OrderPlaced.Line( "BOOK-1", 1 ) ) ) )
                .isEqualTo( new OrderPlaced( id, "ada@example.com", List.of( new OrderPlaced.Line( "BOOK-1", 1 ) ) ) );
    }

}
