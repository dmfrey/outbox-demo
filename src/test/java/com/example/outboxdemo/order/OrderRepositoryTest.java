package com.example.outboxdemo.order;

import com.example.outboxdemo.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Repository test against a real PostgreSQL (Testcontainers) with the real Liquibase schema. */
class OrderRepositoryTest extends AbstractIntegrationTest {

    @Autowired OrderRepository repository;

    private final Order order = new Order( UUID.randomUUID(), "ada@example.com", OrderStatus.PLACED,
            List.of( new OrderLine( "MUG-1", 1 ), new OrderLine( "BOOK-1", 2 ) ) );

    @Test
    void savedOrdersCanBeFoundWithTheirLines() {
        repository.save( order );

        var found = repository.find( order.id() ).orElseThrow();

        assertThat( found.customerEmail() ).isEqualTo( "ada@example.com" );
        assertThat( found.status() ).isEqualTo( OrderStatus.PLACED );
        assertThat( found.lines() ).containsExactly( new OrderLine( "BOOK-1", 2 ), new OrderLine( "MUG-1", 1 ) );
    }

    @Test
    void anUnknownOrderIsEmpty() {
        assertThat( repository.find( UUID.randomUUID() ) ).isEmpty();
    }

    @Test
    void theStatusCanBeUpdated() {
        repository.save( order );

        repository.updateStatus( order.id(), OrderStatus.REJECTED );

        assertThat( repository.find( order.id() ).orElseThrow().status() ).isEqualTo( OrderStatus.REJECTED );
    }

}
