package com.example.outboxdemo.outbox.application.domain.service;

import com.example.outboxdemo.outbox.application.port.in.RelayOutboxMessagesUseCase;
import com.example.outboxdemo.outbox.application.port.out.LoadPendingOutboxMessagesPort;
import com.example.outboxdemo.outbox.application.port.out.MarkOutboxMessagesPublishedPort;
import com.example.outboxdemo.outbox.application.port.out.PublishOutboxMessagesPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The relay's logic: moves rows from the outbox table to the broker.
 *
 * <p>Delivery guarantee is <b>at-least-once</b>. If the process dies after the broker confirmed a
 * batch but before the transaction below commits, those rows are still unpublished and will be
 * sent again. That is why every consumer must be idempotent (see {@code InboxGuard}).
 *
 * <p>{@code FOR UPDATE SKIP LOCKED} (in the persistence adapter) lets several relay instances run
 * side by side without double-sending: each grabs a different set of rows.
 *
 * <p>Deciding <em>when</em> to run - the timer, the poll interval, swallowing and logging failures so the
 * timer keeps firing - is the input adapter's job ({@code OutboxRelayScheduler}), not the use case's.
 */
@Service
class RelayOutboxMessagesService implements RelayOutboxMessagesUseCase {

    private final LoadPendingOutboxMessagesPort loadPendingOutboxMessagesPort;
    private final PublishOutboxMessagesPort publishOutboxMessagesPort;
    private final MarkOutboxMessagesPublishedPort markOutboxMessagesPublishedPort;
    private final TransactionTemplate transactionTemplate;

    RelayOutboxMessagesService(
            LoadPendingOutboxMessagesPort loadPendingOutboxMessagesPort,
            PublishOutboxMessagesPort publishOutboxMessagesPort,
            MarkOutboxMessagesPublishedPort markOutboxMessagesPublishedPort,
            TransactionTemplate transactionTemplate
    ) {
        this.loadPendingOutboxMessagesPort = loadPendingOutboxMessagesPort;
        this.publishOutboxMessagesPort = publishOutboxMessagesPort;
        this.markOutboxMessagesPublishedPort = markOutboxMessagesPublishedPort;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public int execute( RelayOutboxMessagesCommand command ) {
        return transactionTemplate.execute( status -> {
            var pending = loadPendingOutboxMessagesPort.loadPending( command.batchSize() );
            if ( pending.isEmpty() ) {
                return 0;
            }

            // Throws if the broker does not confirm -> transaction rolls back -> rows stay
            // unpublished -> the next poll retries. Nothing is lost, nothing is marked early.
            publishOutboxMessagesPort.publish( pending );
            markOutboxMessagesPublishedPort.markPublished( pending.stream().map( m -> m.id() ).toList() );
            return pending.size();
        } );
    }

}
