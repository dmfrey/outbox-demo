package com.example.outboxdemo.outbox.application.domain.service;

import com.example.outboxdemo.outbox.application.port.in.PurgeOutboxHistoryUseCase.PurgeOutboxHistoryCommand;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

/** The retention rule, with the database faked out: the inbox must outlive the outbox. */
class PurgeOutboxHistoryServiceTest {

    private final List<Instant> outboxCutoffs = new ArrayList<>();
    private final List<Instant> inboxCutoffs = new ArrayList<>();
    private final PurgeOutboxHistoryService service = new PurgeOutboxHistoryService(
            cutoff -> {
                outboxCutoffs.add( cutoff );
                return 3;
            },
            cutoff -> {
                inboxCutoffs.add( cutoff );
                return 5;
            } );

    @Test
    void deletesEachTableAfterItsOwnRetentionAndReportsTheCounts() {
        var before = Instant.now();

        var result = service.execute( new PurgeOutboxHistoryCommand( Duration.ofDays( 7 ), Duration.ofDays( 14 ) ) );

        assertThat( result.outboxMessagesDeleted() ).isEqualTo( 3 );
        assertThat( result.processedMessagesDeleted() ).isEqualTo( 5 );
        assertThat( outboxCutoffs ).singleElement().satisfies( c ->
                assertThat( c ).isCloseTo( before.minus( Duration.ofDays( 7 ) ), within( 5, java.time.temporal.ChronoUnit.SECONDS ) ) );
        assertThat( inboxCutoffs ).singleElement().satisfies( c ->
                assertThat( c ).isCloseTo( before.minus( Duration.ofDays( 14 ) ), within( 5, java.time.temporal.ChronoUnit.SECONDS ) ) );
    }

    @Test
    void refusesToKeepTheInboxShorterThanTheOutbox() {
        assertThatIllegalArgumentException()
                .isThrownBy( () -> service.execute( new PurgeOutboxHistoryCommand( Duration.ofDays( 14 ), Duration.ofDays( 7 ) ) ) )
                .withMessageContaining( "must not be shorter" );

        // Nothing was deleted: the rule is checked before touching either table.
        assertThat( outboxCutoffs ).isEmpty();
        assertThat( inboxCutoffs ).isEmpty();
    }

    @Test
    void equalRetentionIsAllowed() {
        service.execute( new PurgeOutboxHistoryCommand( Duration.ofDays( 7 ), Duration.ofDays( 7 ) ) );

        assertThat( outboxCutoffs ).hasSize( 1 );
        assertThat( inboxCutoffs ).hasSize( 1 );
    }

}
