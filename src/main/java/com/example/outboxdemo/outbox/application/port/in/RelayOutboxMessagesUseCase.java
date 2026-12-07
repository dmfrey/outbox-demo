package com.example.outboxdemo.outbox.application.port.in;

/**
 * One pass of the relay: forward a batch of unpublished outbox messages. Called on a timer by an input adapter
 * ({@code OutboxRelayScheduler}); it could as well be called by a test, a management endpoint or a message.
 */
public interface RelayOutboxMessagesUseCase {

    /**
     * Publishes up to {@code batchSize} pending messages and marks them published, in ONE transaction.
     * If publishing fails the exception propagates, the transaction rolls back and nothing is marked.
     *
     * @return the number of messages relayed
     */
    int execute( RelayOutboxMessagesCommand command );

    record RelayOutboxMessagesCommand( int batchSize ) {
    }

}
