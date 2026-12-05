package com.example.outboxdemo.order.application.domain.service;

import com.example.outboxdemo.order.application.domain.model.Order;
import com.example.outboxdemo.order.application.domain.model.OrderLine;
import com.example.outboxdemo.order.application.domain.model.OrderPlaced;
import com.example.outboxdemo.order.application.domain.model.OrderStatus;
import com.example.outboxdemo.order.application.port.in.PlaceOrderUseCase.PlaceOrderCommand;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test for the use case. The output ports are replaced by lambdas that record what happened:
 * hexagonal architecture makes the domain testable without any infrastructure.
 */
class PlaceOrderServiceTest {

    private final List<String> calls = new ArrayList<>();
    private final List<Order> savedOrders = new ArrayList<>();
    private final List<OrderPlaced> recordedEvents = new ArrayList<>();

    private final PlaceOrderCommand command =
            new PlaceOrderCommand( "ada@example.com", List.of( new OrderLine( "BOOK-1", 2 ) ) );

    @Test
    void savesTheOrderAndRecordsTheEventForTheSameOrder() {
        var service = new PlaceOrderService(
                order -> { calls.add( "save" ); savedOrders.add( order ); },
                event -> { calls.add( "record" ); recordedEvents.add( event ); }
        );

        var order = service.execute( command );

        assertThat( order.status() ).isEqualTo( OrderStatus.PLACED );
        assertThat( savedOrders ).containsExactly( order );
        assertThat( recordedEvents ).containsExactly( OrderPlaced.from( order ) );
    }

    @Test
    void writesTheOrderBeforeTheOutboxRow() {
        var service = new PlaceOrderService(
                order -> calls.add( "save" ),
                event -> calls.add( "record" )
        );

        service.execute( command );

        assertThat( calls ).containsExactly( "save", "record" );
    }

    @Test
    void aFailureWhileRecordingTheEventPropagatesSoTheTransactionRollsBack() {
        var service = new PlaceOrderService(
                savedOrders::add,
                event -> { throw new IllegalStateException( "outbox write failed" ); }
        );

        assertThatThrownBy( () -> service.execute( command ) )
                .isInstanceOf( IllegalStateException.class )
                .hasMessage( "outbox write failed" );
    }

    @Test
    void bothWritesRunInsideOneTransaction() throws NoSuchMethodException {
        // The service must not swallow the exception above, and it must be transactional: together
        // that is what makes "order + outbox row" atomic. (OutboxAtomicityTest proves it end to end.)
        var execute = PlaceOrderService.class.getMethod( "execute", PlaceOrderCommand.class );

        assertThat( execute.isAnnotationPresent( Transactional.class ) ).isTrue();
    }

}
