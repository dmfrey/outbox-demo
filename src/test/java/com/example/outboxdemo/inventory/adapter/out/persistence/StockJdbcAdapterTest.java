package com.example.outboxdemo.inventory.adapter.out.persistence;

import com.example.outboxdemo.AbstractIntegrationTest;
import com.example.outboxdemo.inventory.application.domain.model.ReservationLine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Seed data (BOOK-1: 10, MUG-1: 5, LAPTOP-1: 0) is restored before every test by the base class. */
class StockJdbcAdapterTest extends AbstractIntegrationTest {

    @Autowired StockJdbcAdapter adapter;

    private int available( String sku ) {
        return jdbc.sql( "SELECT available FROM stock WHERE sku = :sku" ).param( "sku", sku ).query( Integer.class ).single();
    }

    @Test
    void reservingDecrementsTheStock() {
        assertThat( adapter.reserve( List.of( new ReservationLine( "BOOK-1", 3 ), new ReservationLine( "MUG-1", 1 ) ) ) ).isTrue();

        assertThat( available( "BOOK-1" ) ).isEqualTo( 7 );
        assertThat( available( "MUG-1" ) ).isEqualTo( 4 );
    }

    @Test
    void reservingExactlyWhatIsLeftIsAllowed() {
        assertThat( adapter.reserve( List.of( new ReservationLine( "MUG-1", 5 ) ) ) ).isTrue();

        assertThat( available( "MUG-1" ) ).isZero();
    }

    @Test
    void insufficientStockForOneLineReservesNothingAtAll() {
        assertThat( adapter.reserve( List.of( new ReservationLine( "BOOK-1", 1 ), new ReservationLine( "LAPTOP-1", 1 ) ) ) ).isFalse();

        assertThat( available( "BOOK-1" ) ).isEqualTo( 10 );
        assertThat( available( "LAPTOP-1" ) ).isZero();
    }

    @Test
    void anUnknownSkuIsRejected() {
        assertThat( adapter.reserve( List.of( new ReservationLine( "NOPE-1", 1 ) ) ) ).isFalse();
    }

}
