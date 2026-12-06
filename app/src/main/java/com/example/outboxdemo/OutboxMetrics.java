package com.example.outboxdemo;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Is the outbox keeping up? Modulith's outbox is the {@code event_publication} table; an incomplete row is an
 * event whose listener has not (yet) succeeded. A stuck or failing listener does not make requests fail, so
 * the backlog has to be observed explicitly. Values are read at scrape time.
 *
 * <ul>
 *   <li>{@code outbox.messages.pending} - incomplete publications. Rises with load or failures, falls back.</li>
 *   <li>{@code outbox.oldest.pending.age} (seconds) - how long the oldest has been waiting. <b>Alert on this</b>:
 *       a healthy system keeps it near zero; a failing listener or a dead mail server makes it grow.</li>
 * </ul>
 */
@Component
class OutboxMetrics implements MeterBinder {

    private final JdbcClient jdbc;

    OutboxMetrics( JdbcClient jdbc ) {
        this.jdbc = jdbc;
    }

    @Override
    public void bindTo( MeterRegistry registry ) {
        Gauge.builder( "outbox.messages.pending", () -> backlog().pending() )
                .description( "Event publications whose listener has not completed" )
                .register( registry );
        Gauge.builder( "outbox.oldest.pending.age", () -> backlog().oldestSeconds() )
                .description( "Age of the oldest incomplete event publication" )
                .baseUnit( "seconds" )
                .register( registry );
    }

    private Backlog backlog() {
        return jdbc.sql( """
                SELECT count(*) AS pending,
                       COALESCE( EXTRACT( EPOCH FROM now() - min( publication_date ) ), 0 )::float8 AS oldest_seconds
                FROM event_publication
                WHERE completion_date IS NULL
                """ )
                .query( ( rs, i ) -> new Backlog( rs.getLong( "pending" ), rs.getDouble( "oldest_seconds" ) ) )
                .single();
    }

    private record Backlog( long pending, double oldestSeconds ) {
    }

}
