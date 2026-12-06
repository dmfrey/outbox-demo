package com.example.outboxdemo;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LESSON 4: what the outbox is FOR. The mail server is down while the events are relayed.
 *
 * <ol>
 *   <li>The order is accepted anyway: it commits together with its outbox row, regardless of email.</li>
 *   <li>The in-process relay runs the consumers inside its own transaction, so a failing consumer rolls the
 *       whole batch back. The outbox rows stay unpublished and the inbox records are not written - nothing is
 *       half-done and nothing is lost. The relay retries on every poll.</li>
 *   <li>The mail server comes back; the next poll succeeds. Each email is sent exactly once, and the stock is
 *       reserved exactly once, even though the batch was attempted many times.</li>
 * </ol>
 *
 * With RabbitMQ the failure handling differs (listener retries, then dead-letter queue); the in-process
 * transport shows the principle most plainly. A message that can never succeed would block the relay here.
 */
@AutoConfigureMockMvc
class FailureAndRetryTest extends AbstractIntegrationTest {

    @Autowired MockMvc mvc;
    /** The real mail sender, wrapped so a test can make it fail and then recover. */
    @MockitoSpyBean JavaMailSender mailSender;

    @Test
    void everythingIsDeliveredExactlyOnceWhenTheMailServerComesBack() throws Exception {
        // 1. The mail server is down.
        Mockito.doThrow( new MailSendException( "SMTP server is down" ) ).when( mailSender ).send( any( SimpleMailMessage.class ) );

        var id = placeOrder( "grace@example.com", "BOOK-1", 1 );

        // 2. The order was accepted, but its events stay unpublished and nothing downstream has happened.
        await().during( Duration.ofSeconds( 3 ) ).atMost( Duration.ofSeconds( 8 ) ).untilAsserted( () -> {
            assertThat( jdbc.sql( "SELECT count(*) FROM outbox_message WHERE published_at IS NULL" ).query( Integer.class ).single() )
                    .isPositive();
            assertThat( jdbc.sql( "SELECT count(*) FROM processed_message" ).query( Integer.class ).single() ).isZero();
            assertThat( stockOf( "BOOK-1" ) ).isEqualTo( 10 );
            assertThat( emailSubjectsFor( "grace@example.com" ) ).isEmpty();
        } );
        mvc.perform( get( "/orders/" + id ) ).andExpect( jsonPath( "$.status" ).value( "PLACED" ) );

        // 3. The mail server is back: the next poll delivers everything.
        Mockito.reset( mailSender );

        await().atMost( Duration.ofSeconds( 20 ) ).untilAsserted( () -> mvc.perform( get( "/orders/" + id ) )
                .andExpect( jsonPath( "$.status" ).value( "CONFIRMED" ) ) );
        await().atMost( Duration.ofSeconds( 20 ) ).untilAsserted( () ->
                assertThat( emailSubjectsFor( "grace@example.com" ) ).hasSize( 2 ) );
        assertThat( stockOf( "BOOK-1" ) ).isEqualTo( 9 );
        await().untilAsserted( () -> assertThat( jdbc.sql( "SELECT count(*) FROM outbox_message WHERE published_at IS NULL" )
                .query( Integer.class ).single() ).isZero() );
    }

    private int stockOf( String sku ) {
        return jdbc.sql( "SELECT available FROM stock WHERE sku = :sku" ).param( "sku", sku ).query( Integer.class ).single();
    }

    private String placeOrder( String email, String sku, int qty ) throws Exception {
        var body = mvc.perform( post( "/orders" ).contentType( MediaType.APPLICATION_JSON ).content( """
                        {"customerEmail":"%s","lines":[{"sku":"%s","quantity":%d}]}""".formatted( email, sku, qty ) ) )
                .andExpect( status().isAccepted() )
                .andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree( body ).path( "id" ).asString();
    }

}
