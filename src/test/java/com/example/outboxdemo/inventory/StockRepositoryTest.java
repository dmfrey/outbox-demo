package com.example.outboxdemo.inventory;

import com.example.outboxdemo.AbstractIntegrationTest;
import com.example.outboxdemo.events.OrderPlaced.Line;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Seed data (BOOK-1: 10, MUG-1: 5, LAPTOP-1: 0) is restored before every test by the base class. */
class StockRepositoryTest extends AbstractIntegrationTest {

    @Autowired StockRepository repository;

    private int available( String sku ) {
        return jdbc.sql( "SELECT available FROM stock WHERE sku = :sku" ).param( "sku", sku ).query( Integer.class ).single();
    }

    @Test
    void reservingDecrementsTheStock() {
        assertThat( repository.reserve( List.of( new Line( "BOOK-1", 3 ), new Line( "MUG-1", 1 ) ) ) ).isTrue();

        assertThat( available( "BOOK-1" ) ).isEqualTo( 7 );
        assertThat( available( "MUG-1" ) ).isEqualTo( 4 );
    }

    @Test
    void insufficientStockForOneLineReservesNothingAtAll() {
        assertThat( repository.reserve( List.of( new Line( "BOOK-1", 1 ), new Line( "LAPTOP-1", 1 ) ) ) ).isFalse();

        assertThat( available( "BOOK-1" ) ).isEqualTo( 10 );
    }

    @Test
    void anUnknownSkuIsRejected() {
        assertThat( repository.reserve( List.of( new Line( "NOPE-1", 1 ) ) ) ).isFalse();
    }

}
