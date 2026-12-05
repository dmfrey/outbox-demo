package com.example.outboxdemo.inventory;

import com.example.outboxdemo.inventory.ReservationRequest.Item;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Persistence test for the inventory module ALONE. The schema (and seed data) come from this module's
 * own migration; there is no orders table anywhere, because inventory only knows SKUs.
 */
@Testcontainers
class StockRepositoryTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer( DockerImageName.parse( "postgres:17" ) );

    static JdbcClient jdbc;
    StockRepository repository;

    @BeforeAll
    static void createSchemaFromTheModulesOwnMigration() {
        var dataSource = new DriverManagerDataSource( postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword() );
        new ResourceDatabasePopulator( new ClassPathResource( "db/changelog/inventory/001-stock.sql" ) ).execute( dataSource );
        jdbc = JdbcClient.create( dataSource );
    }

    @BeforeEach
    void resetStock() {
        jdbc.sql( "UPDATE stock SET available = CASE sku WHEN 'BOOK-1' THEN 10 WHEN 'MUG-1' THEN 5 ELSE 0 END" ).update();
        repository = new StockRepository( jdbc );
    }

    private int available( String sku ) {
        return jdbc.sql( "SELECT available FROM stock WHERE sku = :sku" ).param( "sku", sku ).query( Integer.class ).single();
    }

    @Test
    void reservingDecrementsTheStock() {
        assertThat( repository.reserve( List.of( new Item( "BOOK-1", 3 ), new Item( "MUG-1", 1 ) ) ) ).isTrue();

        assertThat( available( "BOOK-1" ) ).isEqualTo( 7 );
        assertThat( available( "MUG-1" ) ).isEqualTo( 4 );
    }

    @Test
    void insufficientStockForOneItemReservesNothingAtAll() {
        assertThat( repository.reserve( List.of( new Item( "BOOK-1", 1 ), new Item( "LAPTOP-1", 1 ) ) ) ).isFalse();

        assertThat( available( "BOOK-1" ) ).isEqualTo( 10 );
    }

    @Test
    void anUnknownSkuIsRejected() {
        assertThat( repository.reserve( List.of( new Item( "NOPE-1", 1 ) ) ) ).isFalse();
    }

}
