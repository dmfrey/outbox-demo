package com.example.outboxdemo.inventory;

import com.example.outboxdemo.events.OrderPlaced;
import com.example.outboxdemo.events.StockRejected;
import com.example.outboxdemo.events.StockReserved;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InventoryListenerTest {

    private final List<Object> published = new ArrayList<>();
    private final List<OrderPlaced.Line> requested = new ArrayList<>();
    private final UUID orderId = UUID.randomUUID();
    private final OrderPlaced event =
            new OrderPlaced( orderId, "ada@example.com", List.of( new OrderPlaced.Line( "BOOK-1", 2 ) ) );

    private InventoryListener listenerWhereReservationSucceeds( boolean succeeds ) {
        var stock = new StockRepository( null ) {
            @Override
            boolean reserve( List<OrderPlaced.Line> lines ) {
                requested.addAll( lines );
                return succeeds;
            }
        };
        return new InventoryListener( stock, published::add );
    }

    @Test
    void publishesStockReservedWhenStockIsAvailable() {
        listenerWhereReservationSucceeds( true ).on( event );

        assertThat( published ).containsExactly( new StockReserved( orderId, "ada@example.com" ) );
    }

    @Test
    void publishesStockRejectedWhenStockIsInsufficient() {
        listenerWhereReservationSucceeds( false ).on( event );

        assertThat( published ).containsExactly( new StockRejected( orderId, "ada@example.com" ) );
    }

    @Test
    void asksTheRepositoryToReserveTheOrderedLines() {
        listenerWhereReservationSucceeds( true ).on( event );

        assertThat( requested ).containsExactly( new OrderPlaced.Line( "BOOK-1", 2 ) );
    }

}
