package com.example.outboxdemo.inventory.application.domain.service;

import com.example.outboxdemo.inventory.application.domain.model.ReservationLine;
import com.example.outboxdemo.inventory.application.port.in.ReserveStockUseCase.Line;
import com.example.outboxdemo.inventory.application.port.in.ReserveStockUseCase.ReserveStockCommand;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ReserveStockServiceTest {

    private final List<String> recorded = new ArrayList<>();
    private final UUID orderId = UUID.randomUUID();
    private final ReserveStockCommand command =
            new ReserveStockCommand( orderId, "ada@example.com", List.of( new Line( "BOOK-1", 1 ) ) );

    private ReserveStockService serviceWhereReservationSucceeds( boolean succeeds ) {
        return new ReserveStockService(
                lines -> succeeds,
                ( id, email ) -> recorded.add( "reserved:" + id + ":" + email ),
                ( id, email ) -> recorded.add( "rejected:" + id + ":" + email )
        );
    }

    @Test
    void recordsStockReservedWhenEverythingIsAvailable() {
        serviceWhereReservationSucceeds( true ).execute( command );

        assertThat( recorded ).containsExactly( "reserved:" + orderId + ":ada@example.com" );
    }

    @Test
    void recordsStockRejectedWhenStockIsInsufficient() {
        serviceWhereReservationSucceeds( false ).execute( command );

        assertThat( recorded ).containsExactly( "rejected:" + orderId + ":ada@example.com" );
    }

    @Test
    void handsTheOrderLinesToTheStockPort() {
        var seen = new ArrayList<ReservationLine>();
        new ReserveStockService( lines -> { seen.addAll( lines ); return true; }, ( id, e ) -> { }, ( id, e ) -> { } )
                .execute( command );

        assertThat( seen ).containsExactly( new ReservationLine( "BOOK-1", 1 ) );
    }

}
