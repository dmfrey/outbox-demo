package com.example.outboxdemo.outbox.adapter.in.scheduling;

import com.example.outboxdemo.outbox.application.port.in.RelayOutboxMessagesUseCase;
import com.example.outboxdemo.outbox.application.port.in.RelayOutboxMessagesUseCase.RelayOutboxMessagesCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Input adapter: a clock instead of an HTTP request. Thin - it only calls the use case, and decides what a
 * failure means for the <em>timer</em>: log it and try again on the next tick (a task that throws would stop
 * being scheduled).
 */
@Component
public class OutboxRelayScheduler {

    private static final Logger log = LoggerFactory.getLogger( OutboxRelayScheduler.class );

    private final RelayOutboxMessagesUseCase relayOutboxMessages;
    private final int batchSize;

    OutboxRelayScheduler( RelayOutboxMessagesUseCase relayOutboxMessages, @Value( "${outbox.relay.batch-size:50}" ) int batchSize ) {
        this.relayOutboxMessages = relayOutboxMessages;
        this.batchSize = batchSize;
    }

    @Scheduled( fixedDelayString = "${outbox.relay.poll-interval:1s}" )
    public void relayPendingMessages() {
        try {
            var relayed = relayOutboxMessages.execute( new RelayOutboxMessagesCommand( batchSize ) );
            if ( relayed > 0 ) {
                log.debug( "Relayed {} outbox message(s)", relayed );
            }
        } catch ( RuntimeException e ) {
            // Broker down, network blip, a consumer failing in-process, etc. Try again on the next tick.
            log.warn( "Outbox relay failed, will retry: {}", e.getMessage() );
        }
    }

}
