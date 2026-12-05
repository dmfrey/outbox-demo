package com.example.outboxdemo.order;

import com.example.outboxdemo.events.OrderPlaced;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test: no Spring context, no database. The repository is a tiny in-memory subclass and the
 * "event bus" is a lambda that records what was published.
 */
class OrderManagementTest {

    private final List<String> calls = new ArrayList<>();
    private final List<Order> saved = new ArrayList<>();
    private final List<Object> published = new ArrayList<>();

    private final OrderRepository repository = new OrderRepository( null ) {
        @Override
        void save( Order order ) {
            calls.add( "save" );
            saved.add( order );
        }

        @Override
        Optional<Order> find( UUID id ) {
            return saved.stream().filter( o -> o.id().equals( id ) ).findFirst();
        }
    };

    private final OrderManagement management = new OrderManagement( repository, event -> {
        calls.add( "publish" );
        published.add( event );
    } );

    @Test
    void placesAnOrderInStatusPlaced() {
        var order = management.place( "ada@example.com", List.of( new OrderLine( "BOOK-1", 2 ) ) );

        assertThat( order.status() ).isEqualTo( OrderStatus.PLACED );
        assertThat( saved ).containsExactly( order );
    }

    @Test
    void publishesOrderPlacedDescribingTheSameOrder() {
        var order = management.place( "ada@example.com", List.of( new OrderLine( "BOOK-1", 2 ) ) );

        assertThat( published ).containsExactly(
                new OrderPlaced( order.id(), "ada@example.com", List.of( new OrderPlaced.Line( "BOOK-1", 2 ) ) ) );
    }

    @Test
    void savesBeforePublishing() {
        management.place( "ada@example.com", List.of( new OrderLine( "BOOK-1", 1 ) ) );

        assertThat( calls ).containsExactly( "save", "publish" );
    }

    @Test
    void isTransactionalSoModulithStoresTheEventWithTheOrder() throws NoSuchMethodException {
        // The event publication registry joins this transaction; that is the whole "outbox".
        var place = OrderManagement.class.getMethod( "place", String.class, List.class );

        assertThat( place.isAnnotationPresent( Transactional.class ) ).isTrue();
    }

    @Test
    void findsAPlacedOrder() {
        var order = management.place( "ada@example.com", List.of( new OrderLine( "BOOK-1", 1 ) ) );

        assertThat( management.find( order.id() ) ).contains( order );
        assertThat( management.find( UUID.randomUUID() ) ).isEmpty();
    }

}
