package com.example.outboxdemo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.modulith.events.CompletedEventPublications;

import java.time.Duration;

/**
 * Housekeeping for the outbox. Every delivered event leaves a completed row in {@code event_publication};
 * left alone, the table grows forever and slows the queries that look for the incomplete rows.
 *
 * <p>Completed rows are only audit history, so delete the ones older than the retention period
 * ({@code outbox.retention}, default 7 days). Incomplete rows are never touched: they are the work that
 * still has to be delivered. See the README for the alternative, {@code spring.modulith.events.completion-mode}.
 */
@Component
@EnableScheduling
class CompletedPublicationsCleanup {

    private static final Logger log = LoggerFactory.getLogger( CompletedPublicationsCleanup.class );

    private final CompletedEventPublications completed;
    private final Duration retention;

    CompletedPublicationsCleanup( CompletedEventPublications completed, @Value( "${outbox.retention:7d}" ) Duration retention ) {
        this.completed = completed;
        this.retention = retention;
    }

    /** Nightly at 03:30; the schedule is a placeholder like every other threshold in this demo. */
    @Scheduled( cron = "${outbox.cleanup-cron:0 30 3 * * *}" )
    void purge() {
        purgeOlderThan( retention );
    }

    void purgeOlderThan( Duration age ) {
        completed.deletePublicationsOlderThan( age );
        log.info( "Deleted completed event publications older than {}", age );
    }

}
