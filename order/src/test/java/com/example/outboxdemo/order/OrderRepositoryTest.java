package com.example.outboxdemo.order;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Persistence test for the order module ALONE: a real PostgreSQL in a container, with the schema
 * created from this module's own migration file. No Spring context, no other module, no app.
 */
@Testcontainers
class OrderRepositoryTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer( DockerImageName.parse( "postgres:17" ) );

    static JdbcClient jdbc;
    OrderRepository repository;

    @BeforeAll
    static void createSchemaFromTheModulesOwnMigration() {
        var dataSource = new DriverManagerDataSource( postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword() );
        new ResourceDatabasePopulator( new ClassPathResource( "db/changelog/order/001-orders.sql" ) ).execute( dataSource );
        jdbc = JdbcClient.create( dataSource );
    }

    @BeforeEach
    void clean() {
        jdbc.sql( "TRUNCATE order_line, orders" ).update();
        repository = new OrderRepository( jdbc );
    }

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

        repository.updateStatus( order.id(), OrderStatus.CONFIRMED );

        assertThat( repository.find( order.id() ).orElseThrow().status() ).isEqualTo( OrderStatus.CONFIRMED );
    }

}
