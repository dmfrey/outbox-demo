package com.example.outboxdemo.outbox.application.port.out;

import java.time.Instant;

public interface DeletePublishedOutboxMessagesPort {

    /** Deletes outbox rows published before the cutoff; unpublished rows are never touched. Returns the number deleted. */
    int deletePublishedBefore( Instant cutoff );

}
