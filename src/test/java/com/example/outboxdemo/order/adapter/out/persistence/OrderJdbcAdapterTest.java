package com.example.outboxdemo.order.adapter.out.persistence;

import com.example.outboxdemo.AbstractIntegrationTest;
import com.example.outboxdemo.order.application.domain.model.Order;
import com.example.outboxdemo.order.application.domain.model.OrderLine;
import com.example.outboxdemo.order.application.domain.model.OrderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderJdbcAdapterTest extends AbstractIntegrationTest {

    @Autowired OrderJdbcAdapter adapter;

    private final Order order = Order.place( "ada@example.com",
            List.of( new OrderLine( "MUG-1", 1 ), new OrderLine( "BOOK-1", 2 ) ) );

    @Test
    void savedOrdersCanBeLoadedWithTheirLines() {
        adapter.save( order );

        var loaded = adapter.load( order.id() ).orElseThrow();

        assertThat( loaded.id() ).isEqualTo( order.id() );
        assertThat( loaded.customerEmail() ).isEqualTo( "ada@example.com" );
        assertThat( loaded.status() ).isEqualTo( OrderStatus.PLACED );
        // loaded ordered by sku
        assertThat( loaded.lines() ).containsExactly( new OrderLine( "BOOK-1", 2 ), new OrderLine( "MUG-1", 1 ) );
    }

    @Test
    void anUnknownOrderIsEmpty() {
        assertThat( adapter.load( UUID.randomUUID() ) ).isEmpty();
    }

    @Test
    void theStatusCanBeUpdated() {
        adapter.save( order );

        adapter.updateStatus( order.id(), OrderStatus.CONFIRMED );

        assertThat( adapter.load( order.id() ).orElseThrow().status() ).isEqualTo( OrderStatus.CONFIRMED );
    }

}
