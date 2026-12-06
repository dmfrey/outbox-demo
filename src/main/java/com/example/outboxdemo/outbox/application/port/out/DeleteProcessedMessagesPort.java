package com.example.outboxdemo.outbox.application.port.out;

import java.time.Instant;

public interface DeleteProcessedMessagesPort {

    /** Deletes inbox records processed before the cutoff. Returns the number deleted. */
    int deleteProcessedBefore( Instant cutoff );

}
