package com.example.outboxdemo.notification.adapter.out.email;

import com.example.outboxdemo.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/** Adapter test against a real SMTP server: Mailpit in a Testcontainers container. */
class SmtpEmailAdapterTest extends AbstractIntegrationTest {

    @Autowired SmtpEmailAdapter adapter;

    @Test
    void sendsAnEmailThatArrivesAtTheSmtpServer() {
        adapter.send( "grace@example.com", "Hello from the adapter test", "Body text" );

        assertThat( emailSubjectsFor( "grace@example.com" ) ).containsExactly( "Hello from the adapter test" );
    }

}
