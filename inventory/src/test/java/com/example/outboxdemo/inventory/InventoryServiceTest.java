package com.example.outboxdemo.inventory;

import com.example.outboxdemo.inventory.InventoryService.Outcome;
import com.example.outboxdemo.inventory.ReservationRequest.Item;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InventoryServiceTest {

    private final List<Item> requested = new ArrayList<>();
    private final ReservationRequest request =
            new ReservationRequest( UUID.randomUUID(), List.of( new Item( "BOOK-1", 2 ) ) );

    private InventoryService serviceWhereReservationSucceeds( boolean succeeds ) {
        return new InventoryService( new StockRepository( null ) {
            @Override
            boolean reserve( List<Item> items ) {
                requested.addAll( items );
                return succeeds;
            }
        } );
    }

    @Test
    void reportsReservedWhenAllItemsAreAvailable() {
        assertThat( serviceWhereReservationSucceeds( true ).reserve( request ) ).isEqualTo( Outcome.RESERVED );
    }

    @Test
    void reportsInsufficientStockOtherwise() {
        assertThat( serviceWhereReservationSucceeds( false ).reserve( request ) ).isEqualTo( Outcome.INSUFFICIENT_STOCK );
    }

    @Test
    void passesOnlyTheItemsToTheRepository() {
        serviceWhereReservationSucceeds( true ).reserve( request );

        assertThat( requested ).containsExactly( new Item( "BOOK-1", 2 ) );
    }

}
