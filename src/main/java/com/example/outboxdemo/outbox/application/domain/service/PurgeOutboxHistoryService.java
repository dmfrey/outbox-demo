package com.example.outboxdemo.outbox.application.domain.service;

import com.example.outboxdemo.outbox.application.port.in.PurgeOutboxHistoryUseCase;
import com.example.outboxdemo.outbox.application.port.out.DeleteProcessedMessagesPort;
import com.example.outboxdemo.outbox.application.port.out.DeletePublishedOutboxMessagesPort;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
class PurgeOutboxHistoryService implements PurgeOutboxHistoryUseCase {

    private final DeletePublishedOutboxMessagesPort deletePublishedOutboxMessagesPort;
    private final DeleteProcessedMessagesPort deleteProcessedMessagesPort;

    PurgeOutboxHistoryService( DeletePublishedOutboxMessagesPort deletePublishedOutboxMessagesPort,
                               DeleteProcessedMessagesPort deleteProcessedMessagesPort ) {
        this.deletePublishedOutboxMessagesPort = deletePublishedOutboxMessagesPort;
        this.deleteProcessedMessagesPort = deleteProcessedMessagesPort;
    }

    /**
     * THE RULE: the inbox must outlive the outbox. A duplicate can only be produced while the message is still
     * around to be sent (an unpublished outbox row, or a copy in the broker). If the inbox record were deleted
     * first, a late duplicate would no longer be recognised and would be processed again - the very thing the
     * inbox exists to prevent. Keeping inbox records at least as long as published outbox rows is the minimum;
     * in practice add the longest time a message can sit in a broker queue or dead-letter queue before replay.
     */
    @Override
    public PurgeOutboxHistoryResult execute( PurgeOutboxHistoryCommand command ) {
        if ( command.inboxRetention().compareTo( command.outboxRetention() ) < 0 ) {
            throw new IllegalArgumentException( "Inbox retention (" + command.inboxRetention()
                    + ") must not be shorter than outbox retention (" + command.outboxRetention()
                    + "): a late duplicate would no longer be recognised" );
        }
        var now = Instant.now();
        // Only PUBLISHED outbox rows are deleted: unpublished rows are work still to be done.
        var outbox = deletePublishedOutboxMessagesPort.deletePublishedBefore( now.minus( command.outboxRetention() ) );
        var inbox = deleteProcessedMessagesPort.deleteProcessedBefore( now.minus( command.inboxRetention() ) );
        return new PurgeOutboxHistoryResult( outbox, inbox );
    }

}
