package com.example.outboxdemo.order.application.domain.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pure unit tests: no Spring, no containers, runs in milliseconds. */
class OrderTest {

    @Test
    void aNewOrderIsPlacedAndGetsAnId() {
        var order = Order.place( "ada@example.com", List.of( new OrderLine( "BOOK-1", 2 ) ) );

        assertThat( order.id() ).isNotNull();
        assertThat( order.status() ).isEqualTo( OrderStatus.PLACED );
        assertThat( order.customerEmail() ).isEqualTo( "ada@example.com" );
    }

    @Test
    void theOrderKeepsItsOwnCopyOfTheLines() {
        var lines = new ArrayList<>( List.of( new OrderLine( "BOOK-1", 1 ) ) );

        var order = Order.place( "ada@example.com", lines );
        lines.add( new OrderLine( "MUG-1", 1 ) );

        assertThat( order.lines() ).containsExactly( new OrderLine( "BOOK-1", 1 ) );
        assertThatThrownBy( () -> order.lines().add( new OrderLine( "MUG-1", 1 ) ) )
                .isInstanceOf( UnsupportedOperationException.class );
    }

    @Test
    void theOrderPlacedEventCarriesEverythingConsumersNeed() {
        var order = Order.place( "ada@example.com", List.of( new OrderLine( "BOOK-1", 2 ) ) );

        var event = OrderPlaced.from( order );

        assertThat( event.orderId() ).isEqualTo( order.id() );
        assertThat( event.customerEmail() ).isEqualTo( "ada@example.com" );
        assertThat( event.lines() ).isEqualTo( order.lines() );
        assertThat( OrderPlaced.EVENT_TYPE ).isEqualTo( "order.placed" );
    }

}
