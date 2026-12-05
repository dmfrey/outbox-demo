package com.example.outboxdemo.notification;

import com.example.outboxdemo.events.OrderPlaced;
import com.example.outboxdemo.events.StockRejected;
import com.example.outboxdemo.events.StockReserved;
import com.example.outboxdemo.notification.OrderNotification.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderNotificationMapperTest {

    private final UUID orderId = UUID.randomUUID();

    @Test
    void orderPlacedBecomesReceived() {
        var event = new OrderPlaced( orderId, "ada@example.com", List.of( new OrderPlaced.Line( "BOOK-1", 1 ) ) );

        assertThat( OrderNotificationMapper.from( event ) )
                .isEqualTo( new OrderNotification( orderId, "ada@example.com", Kind.RECEIVED ) );
    }

    @Test
    void stockReservedBecomesConfirmed() {
        assertThat( OrderNotificationMapper.from( new StockReserved( orderId, "ada@example.com" ) ) )
                .isEqualTo( new OrderNotification( orderId, "ada@example.com", Kind.CONFIRMED ) );
    }

    @Test
    void stockRejectedBecomesBackordered() {
        assertThat( OrderNotificationMapper.from( new StockRejected( orderId, "ada@example.com" ) ) )
                .isEqualTo( new OrderNotification( orderId, "ada@example.com", Kind.BACKORDERED ) );
    }

}
