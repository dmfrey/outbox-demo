package com.example.outboxdemo.outbox.application.port.in;

import java.time.Duration;

/**
 * Housekeeping: deletes the history the pattern leaves behind. Published outbox rows and inbox records are
 * only audit trail - nothing reads them to do work - but both tables grow with every event.
 */
public interface PurgeOutboxHistoryUseCase {

    PurgeOutboxHistoryResult execute( PurgeOutboxHistoryCommand command );

    /**
     * @param outboxRetention how long to keep published {@code outbox_message} rows
     * @param inboxRetention  how long to keep {@code processed_message} (inbox) records; must not be shorter
     *                        than {@code outboxRetention} - see {@code PurgeOutboxHistoryService}
     */
    record PurgeOutboxHistoryCommand( Duration outboxRetention, Duration inboxRetention ) {
    }

    record PurgeOutboxHistoryResult( int outboxMessagesDeleted, int processedMessagesDeleted ) {
    }

}
