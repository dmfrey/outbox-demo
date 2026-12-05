package com.example.outboxdemo.order;

import com.example.outboxdemo.events.StockRejected;
import com.example.outboxdemo.events.StockReserved;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StockResultListenerTest {

    private final Map<UUID, OrderStatus> statuses = new HashMap<>();
    private final StockResultListener listener = new StockResultListener( new OrderRepository( null ) {
        @Override
        void updateStatus( UUID id, OrderStatus status ) {
            statuses.put( id, status );
        }
    } );
    private final UUID orderId = UUID.randomUUID();

    @Test
    void reservedStockConfirmsTheOrder() {
        listener.on( new StockReserved( orderId, "ada@example.com" ) );

        assertThat( statuses ).containsEntry( orderId, OrderStatus.CONFIRMED );
    }

    @Test
    void rejectedStockRejectsTheOrder() {
        listener.on( new StockRejected( orderId, "ada@example.com" ) );

        assertThat( statuses ).containsEntry( orderId, OrderStatus.REJECTED );
    }

}
