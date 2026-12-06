package com.example.outboxdemo.outbox.adapter.in.scheduling;

import com.example.outboxdemo.outbox.application.port.in.PurgeOutboxHistoryUseCase;
import com.example.outboxdemo.outbox.application.port.in.PurgeOutboxHistoryUseCase.PurgeOutboxHistoryCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Input adapter: a clock instead of an HTTP request. Thin - it only calls the use case. The retention periods
 * and the schedule are placeholders; choose them from how long you want to be able to answer "what happened to
 * message X?" and how long a redelivery can take.
 */
@Component
class OutboxHousekeepingScheduler {

    private static final Logger log = LoggerFactory.getLogger( OutboxHousekeepingScheduler.class );

    private final PurgeOutboxHistoryUseCase purgeOutboxHistory;
    private final Duration outboxRetention;
    private final Duration inboxRetention;

    OutboxHousekeepingScheduler(
            PurgeOutboxHistoryUseCase purgeOutboxHistory,
            @Value( "${outbox.housekeeping.outbox-retention:7d}" ) Duration outboxRetention,
            @Value( "${outbox.housekeeping.inbox-retention:14d}" ) Duration inboxRetention
    ) {
        this.purgeOutboxHistory = purgeOutboxHistory;
        this.outboxRetention = outboxRetention;
        this.inboxRetention = inboxRetention;
    }

    @Scheduled( cron = "${outbox.housekeeping.cron:0 30 3 * * *}" )
    void purge() {
        var result = purgeOutboxHistory.execute( new PurgeOutboxHistoryCommand( outboxRetention, inboxRetention ) );
        log.info( "Housekeeping deleted {} published outbox message(s) and {} inbox record(s)",
                result.outboxMessagesDeleted(), result.processedMessagesDeleted() );
    }

}
