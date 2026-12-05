package com.example.outboxdemo.inventory;

import com.example.outboxdemo.events.OrderPlaced;
import com.example.outboxdemo.events.StockRejected;
import com.example.outboxdemo.events.StockReserved;
import com.example.outboxdemo.inventory.ReservationRequest.Item;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The module's edge: shared event in, inventory's own {@link ReservationRequest} inside, shared event out. */
class InventoryListenerTest {

    private final List<Object> published = new ArrayList<>();
    private final List<ReservationRequest> requests = new ArrayList<>();
    private final UUID orderId = UUID.randomUUID();
    private final OrderPlaced event =
            new OrderPlaced( orderId, "ada@example.com", List.of( new OrderPlaced.Line( "BOOK-1", 2 ) ) );

    private InventoryListener listenerWhereReservationSucceeds( boolean succeeds ) {
        var service = new InventoryService( null ) {
            @Override
            Outcome reserve( ReservationRequest request ) {
                requests.add( request );
                return succeeds ? Outcome.RESERVED : Outcome.INSUFFICIENT_STOCK;
            }
        };
        return new InventoryListener( service, published::add );
    }

    @Test
    void translatesTheSharedEventIntoInventorysOwnRequest() {
        listenerWhereReservationSucceeds( true ).on( event );

        assertThat( requests ).containsExactly( new ReservationRequest( orderId, List.of( new Item( "BOOK-1", 2 ) ) ) );
    }

    @Test
    void publishesStockReservedAndPassesTheCustomerEmailThrough() {
        listenerWhereReservationSucceeds( true ).on( event );

        assertThat( published ).containsExactly( new StockReserved( orderId, "ada@example.com" ) );
    }

    @Test
    void publishesStockRejectedWhenStockIsInsufficient() {
        listenerWhereReservationSucceeds( false ).on( event );

        assertThat( published ).containsExactly( new StockRejected( orderId, "ada@example.com" ) );
    }

}
