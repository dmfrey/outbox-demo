package com.example.outboxdemo.outbox.application.domain.service;

import com.example.outboxdemo.outbox.application.domain.model.OutboxMessage;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The relay's behaviour under success and failure, with the database and broker faked out. */
class OutboxRelayTest {

    /** Just enough of a transaction manager to see whether the relay's work committed or rolled back. */
    static class RecordingTransactionManager implements PlatformTransactionManager {

        int commits;
        int rollbacks;

        @Override
        public TransactionStatus getTransaction( TransactionDefinition definition ) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit( TransactionStatus status ) {
            commits++;
        }

        @Override
        public void rollback( TransactionStatus status ) {
            rollbacks++;
        }

    }

    private final RecordingTransactionManager transactionManager = new RecordingTransactionManager();
    private final List<UUID> markedPublished = new ArrayList<>();
    private final List<OutboxMessage> published = new ArrayList<>();

    private final OutboxMessage first = new OutboxMessage( UUID.randomUUID(), "order", "1", "order.placed", "{}" );
    private final OutboxMessage second = new OutboxMessage( UUID.randomUUID(), "order", "2", "order.placed", "{}" );

    private OutboxRelay relay( List<OutboxMessage> pending, java.util.function.Consumer<List<OutboxMessage>> publisher ) {
        return new OutboxRelay(
                limit -> pending.stream().limit( limit ).toList(),
                publisher::accept,
                ( Collection<UUID> ids ) -> markedPublished.addAll( ids ),
                new TransactionTemplate( transactionManager ),
                10
        );
    }

    @Test
    void publishesPendingMessagesThenMarksThemPublishedInOneTransaction() {
        relay( List.of( first, second ), published::addAll ).relayPendingMessages();

        assertThat( published ).containsExactly( first, second );
        assertThat( markedPublished ).containsExactly( first.id(), second.id() );
        assertThat( transactionManager.commits ).isEqualTo( 1 );
        assertThat( transactionManager.rollbacks ).isZero();
    }

    @Test
    void respectsTheBatchSize() {
        var many = new ArrayList<OutboxMessage>();
        for ( int i = 0; i < 25; i++ ) {
            many.add( new OutboxMessage( UUID.randomUUID(), "order", "" + i, "order.placed", "{}" ) );
        }

        relay( many, published::addAll ).relayPendingMessages();

        assertThat( published ).hasSize( 10 );
    }

    @Test
    void doesNothingWhenThereIsNothingToSend() {
        relay( List.of(), published::addAll ).relayPendingMessages();

        assertThat( published ).isEmpty();
        assertThat( markedPublished ).isEmpty();
    }

    @Test
    void whenTheBrokerFailsNothingIsMarkedPublishedAndTheTransactionRollsBack() {
        var relay = relay( List.of( first ), batch -> { throw new IllegalStateException( "broker down" ); } );

        relay.relayPendingMessages(); // must not throw: the scheduler would stop calling a failing task

        assertThat( markedPublished ).isEmpty();
        assertThat( transactionManager.rollbacks ).isEqualTo( 1 );
        assertThat( transactionManager.commits ).isZero();
    }

}
