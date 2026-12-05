package com.example.outboxdemo.outbox.application.domain.service;

import com.example.outboxdemo.outbox.application.domain.model.OutboxMessage;
import com.example.outboxdemo.outbox.application.port.in.RecordOutboxMessageUseCase.RecordOutboxMessageCommand;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RecordOutboxMessageServiceTest {

    private final List<OutboxMessage> saved = new ArrayList<>();
    private final RecordOutboxMessageService service =
            new RecordOutboxMessageService( saved::add, JsonMapper.builder().build() );

    @Test
    void storesThePayloadAsJsonAlongWithTheEnvelopeFields() {
        service.execute( new RecordOutboxMessageCommand( "order", "42", "order.placed", Map.of( "total", 3 ) ) );

        assertThat( saved ).singleElement().satisfies( message -> {
            assertThat( message.id() ).isNotNull();
            assertThat( message.aggregateType() ).isEqualTo( "order" );
            assertThat( message.aggregateId() ).isEqualTo( "42" );
            assertThat( message.eventType() ).isEqualTo( "order.placed" );
            assertThat( message.payload() ).isEqualTo( "{\"total\":3}" );
        } );
    }

    @Test
    void everyMessageGetsItsOwnId() {
        var command = new RecordOutboxMessageCommand( "order", "42", "order.placed", Map.of() );

        service.execute( command );
        service.execute( command );

        assertThat( saved ).extracting( OutboxMessage::id ).doesNotHaveDuplicates();
    }

    @Test
    void refusesToRunWithoutAnExistingTransaction() throws NoSuchMethodException {
        // MANDATORY is the heart of the pattern: join the caller's transaction or fail loudly.
        var execute = RecordOutboxMessageService.class.getMethod( "execute", RecordOutboxMessageCommand.class );

        assertThat( execute.getAnnotation( Transactional.class ).propagation() ).isEqualTo( Propagation.MANDATORY );
    }

}
