package com.example.outboxdemo.outbox.adapter.in.metrics;

import com.example.outboxdemo.outbox.application.port.in.GetOutboxBacklogUseCase;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.stereotype.Component;

/**
 * Input adapter: publishes the outbox backlog as two gauges. The values are read when the metrics are scraped
 * (a cheap query on the partial index of unpublished rows), so there is no extra thread and nothing to keep in sync.
 *
 * <ul>
 *   <li>{@code outbox.messages.pending} - rows waiting to be published. Rises with load, falls back.</li>
 *   <li>{@code outbox.oldest.pending.age} (seconds) - how long the oldest has waited. <b>This is the one to
 *       alert on</b>: a healthy relay keeps it near the poll interval; a stuck relay makes it grow without bound.</li>
 * </ul>
 */
@Component
class OutboxMetrics implements MeterBinder {

    private final GetOutboxBacklogUseCase getOutboxBacklog;

    OutboxMetrics( GetOutboxBacklogUseCase getOutboxBacklog ) {
        this.getOutboxBacklog = getOutboxBacklog;
    }

    @Override
    public void bindTo( MeterRegistry registry ) {
        Gauge.builder( "outbox.messages.pending", () -> getOutboxBacklog.execute().pending() )
                .description( "Outbox messages recorded but not yet published" )
                .register( registry );
        Gauge.builder( "outbox.oldest.pending.age", () -> getOutboxBacklog.execute().oldestPending().toMillis() / 1000.0 )
                .description( "Age of the oldest unpublished outbox message" )
                .baseUnit( "seconds" )
                .register( registry );
    }

}
