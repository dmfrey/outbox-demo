package com.example.outboxdemo.events;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.events.Externalized;

import static org.assertj.core.api.Assertions.assertThat;

/** The broker contract (exchange + routing key) is part of the events' public API; pin it down. */
class ExternalizedEventsTest {

    @Test
    void eventsAreForwardedToTheDomainEventsExchangeWithTheirOwnRoutingKey() {
        assertThat( target( OrderPlaced.class ) ).isEqualTo( "domain.events::order.placed" );
        assertThat( target( StockReserved.class ) ).isEqualTo( "domain.events::inventory.stock-reserved" );
        assertThat( target( StockRejected.class ) ).isEqualTo( "domain.events::inventory.stock-rejected" );
    }

    private static String target( Class<?> event ) {
        return event.getAnnotation( Externalized.class ).value();
    }

}
