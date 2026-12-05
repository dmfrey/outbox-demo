package com.example.outboxdemo.notification.application.domain.service;

import com.example.outboxdemo.notification.application.port.in.SendOrderEmailUseCase.Kind;
import com.example.outboxdemo.notification.application.port.in.SendOrderEmailUseCase.SendOrderEmailCommand;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SendOrderEmailServiceTest {

    record Sent( String to, String subject, String body ) {
    }

    private final List<Sent> sent = new ArrayList<>();
    private final SendOrderEmailService service =
            new SendOrderEmailService( ( to, subject, body ) -> sent.add( new Sent( to, subject, body ) ) );
    private final UUID orderId = UUID.randomUUID();

    @ParameterizedTest
    @CsvSource( {
            "RECEIVED,We received your order %s",
            "CONFIRMED,Your order %s is confirmed",
            "BACKORDERED,Your order %s is backordered"
    } )
    void eachKindOfNotificationHasItsOwnSubject( Kind kind, String subjectTemplate ) {
        service.execute( new SendOrderEmailCommand( orderId, "ada@example.com", kind ) );

        assertThat( sent ).singleElement().satisfies( email -> {
            assertThat( email.to() ).isEqualTo( "ada@example.com" );
            assertThat( email.subject() ).isEqualTo( subjectTemplate.formatted( orderId ) );
        } );
    }

    @Test
    void theBodyRepeatsTheSubjectAndSaysThanks() {
        service.execute( new SendOrderEmailCommand( orderId, "ada@example.com", Kind.CONFIRMED ) );

        assertThat( sent.getFirst().body() )
                .startsWith( sent.getFirst().subject() )
                .endsWith( "Thanks for shopping with us!" );
    }

}
