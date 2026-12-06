package com.example.outboxdemo.outbox.adapter.out.persistence;

import com.example.outboxdemo.outbox.application.domain.model.OutboxMessage;
import com.example.outboxdemo.outbox.application.port.out.DeleteProcessedMessagesPort;
import com.example.outboxdemo.outbox.application.port.out.DeletePublishedOutboxMessagesPort;
import com.example.outboxdemo.outbox.application.port.in.GetOutboxBacklogUseCase.OutboxBacklog;
import com.example.outboxdemo.outbox.application.port.out.LoadOutboxBacklogPort;
import com.example.outboxdemo.outbox.application.port.out.LoadPendingOutboxMessagesPort;
import com.example.outboxdemo.outbox.application.port.out.MarkOutboxMessagesPublishedPort;
import com.example.outboxdemo.outbox.application.port.out.SaveOutboxMessagePort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
class OutboxJdbcAdapter implements SaveOutboxMessagePort, LoadPendingOutboxMessagesPort, MarkOutboxMessagesPublishedPort,
        DeletePublishedOutboxMessagesPort, DeleteProcessedMessagesPort, LoadOutboxBacklogPort {

    private final JdbcClient jdbc;

    OutboxJdbcAdapter( JdbcClient jdbc ) {
        this.jdbc = jdbc;
    }

    @Override
    public void save( OutboxMessage m ) {
        jdbc.sql( """
                INSERT INTO outbox_message (id, aggregate_type, aggregate_id, event_type, payload)
                VALUES (:id, :aggregateType, :aggregateId, :eventType, CAST(:payload AS jsonb))
                """ )
                .param( "id", m.id() )
                .param( "aggregateType", m.aggregateType() )
                .param( "aggregateId", m.aggregateId() )
                .param( "eventType", m.eventType() )
                .param( "payload", m.payload() )
                .update();
    }

    @Override
    public List<OutboxMessage> loadPending( int limit ) {
        // SKIP LOCKED: rows another relay instance has locked are skipped rather than waited on.
        return jdbc.sql( """
                SELECT id, aggregate_type, aggregate_id, event_type, payload::text AS payload
                FROM outbox_message
                WHERE published_at IS NULL
                ORDER BY created_at, id
                LIMIT :limit
                FOR UPDATE SKIP LOCKED
                """ )
                .param( "limit", limit )
                .query( ( rs, i ) -> new OutboxMessage(
                        rs.getObject( "id", UUID.class ),
                        rs.getString( "aggregate_type" ),
                        rs.getString( "aggregate_id" ),
                        rs.getString( "event_type" ),
                        rs.getString( "payload" ) ) )
                .list();
    }

    @Override
    public void markPublished( Collection<UUID> ids ) {
        jdbc.sql( "UPDATE outbox_message SET published_at = now() WHERE id IN (:ids)" )
                .param( "ids", ids )
                .update();
    }

    @Override
    public int deletePublishedBefore( Instant cutoff ) {
        // published_at IS NOT NULL: an unpublished row is work still to be done and is never deleted.
        return jdbc.sql( "DELETE FROM outbox_message WHERE published_at IS NOT NULL AND published_at < :cutoff" )
                .param( "cutoff", Timestamp.from( cutoff ) )
                .update();
    }

    @Override
    public int deleteProcessedBefore( Instant cutoff ) {
        return jdbc.sql( "DELETE FROM processed_message WHERE processed_at < :cutoff" )
                .param( "cutoff", Timestamp.from( cutoff ) )
                .update();
    }

    @Override
    public OutboxBacklog loadBacklog() {
        // Read-only and cheap: served by the partial index on unpublished rows. No FOR UPDATE - this must never
        // interfere with the relay.
        return jdbc.sql( """
                SELECT count(*) AS pending,
                       COALESCE( EXTRACT( EPOCH FROM now() - min( created_at ) ), 0 )::float8 AS oldest_seconds
                FROM outbox_message
                WHERE published_at IS NULL
                """ )
                .query( ( rs, i ) -> new OutboxBacklog( rs.getLong( "pending" ),
                        Duration.ofMillis( (long) ( rs.getDouble( "oldest_seconds" ) * 1000 ) ) ) )
                .single();
    }

}
